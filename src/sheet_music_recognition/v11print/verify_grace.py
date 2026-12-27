# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Prove the retained geometry reproduces all accepted written and sounding clocks."""
from collections import defaultdict
from math import isclose
from struct import pack, unpack


def _require(condition):
    if not condition:
        raise ValueError("Cannot reconstruct accepted grace placements from guide")


def _f(value):
    return unpack(">f", pack(">f", value))[0]


def _eq(a, b):
    _require(isclose(a, b, rel_tol=0, abs_tol=1e-7))


def _duration(note):
    b, dots = note["beamCount"], note["augmentationDots"]
    value = _f(note["unbeamedDurationBeats"])
    _require(0 <= b <= 4 and 0 <= dots <= 2)
    _require(value == 0 if b else value in (1, 2, 4))
    return (1 / (1 << b) if b else value) * (1, 1.5, 1.75)[dots]


def _x(note):
    return _f(note["positionInMeasure"])


def _columns(notes, lane):
    result = []
    for i in lane:
        n = notes[i]
        if result and _x(n) - _x(notes[result[-1][0]]) <= .008:
            first = notes[result[-1][0]]
            _require(len(result[-1]) == 1 and n["staffStep"] != first["staffStep"]
                     and n["stemDirection"] == first["stemDirection"] != 0
                     and _duration(first) == _duration(n))
            result[-1].append(i)
        else:
            _require(not result or _x(n) - _x(notes[result[-1][-1]]) >= .025)
            result.append([i])
    _require(result)
    return result


def verify(page):
    score = page["score"]
    notes, events = score["notes"], page["events"]
    bars = defaultdict(list)
    total = len(score["measures"])
    _require(page.get("crossStaffGrace") is not None and 2 <= total <= 10000
             and total == len(page["measureBeats"]) and len(notes) == len(events) <= 100000
             and not score["multiRestGroups"] and len(score["meterChanges"]) == 1)
    meter = score["meterChanges"][0]
    _require(meter["measureIndex"] == 0 and 1 <= meter["numerator"] <= 32
             and meter["denominator"] in (2, 4, 8))
    span = 4 * meter["numerator"] / meter["denominator"]
    for i, n in enumerate(notes):
        s, m = n["staffIndex"], n["measureIndex"]
        _require(s in (0, 1) and n["staffCount"] == 2 and 0 <= m < total
                 and n["clefBottomDiatonic"] == (30, 18)[s]
                 and n.get("kind","PITCHED") == "PITCHED" and n["visualSize"] == "FULL"
                 and 0 <= _x(n) <= 1 and 0 <= _f(n["pageY"]) <= 1
                 and n["tupletDivisor"] == n["tupletNormalNotes"] == 1
                 and not n["tiedFromPrevious"] and not n["boundaryTies"]
                 and n["leadingRestBeats"] == n["followingRestBeats"] == 0
                 and not n["articulations"] & ~(32768 | 31))
        _require(events[i]["sourceNoteIndex"] == i and events[i]["measureIndex"] == m
                 and events[i]["staffIndex"] == s)
        bars[m].append(i)
    rests = score["rests"]
    _require(len(rests) <= 1 and len(bars) == total and total - len(rests) >= 2)
    offset = 0

    def check(i, start, length, owner=-1, order=-1, count=0, delay=0):
        ev = events[i]
        w = ev["writtenPlacement"]
        _eq(ev["startBeat"], offset + start + delay)
        _eq(ev["durationBeats"], length - delay)
        _eq(w["onsetBeats"], 0 if count else start)
        _eq(w["durationBeats"], .5 if count else length)
        _eq(w["stealPercent"], 20 / count if count else 0)
        _require(w["principalIndex"] == owner and w["ordinal"] == order and w["afterGrace"] is False)

    for m in range(total):
        _require(not score["measures"][m].get("cadenceQuarterBeats", 0))
        ids = sorted(bars[m], key=lambda i: _x(notes[i]))
        if m == 0 and rests:
            rest = rests[0]
            n = notes[ids[0]]
            length = _duration(n)
            _require(len(ids)==1 and rest["measureIndex"]==0 and rest["staffIndex"]==1
                     and rest["staffCount"]==2 and rest["kind"]=="LITERAL"
                     and not n["articulations"] & 32768 and n["staffIndex"]==0 and length<span)
            _eq(length, rest["durationBeats"])
            _eq(page["measureBeats"][m],length)
            check(ids[0],0,length)
            offset += length
            continue
        _eq(page["measureBeats"][m], span)
        g = [i for i in ids if notes[i]["articulations"] & 32768]
        size = len(g)
        _require(6 <= size <= 64)
        lower = sum(notes[i]["staffIndex"] for i in g)
        _require(2 <= lower <= size - 2)
        for k, i in enumerate(g):
            n = notes[i]
            _require(n["staffIndex"] == int(k < lower) and n["beamCount"]==1
                     and _duration(n)==.5 and n["stemDirection"]==(1 if k < lower else -1))
            if k:
                prev = notes[g[k-1]]
                _require(_x(prev)<_x(n) and _f(prev["pageY"])>_f(n["pageY"]))
        for staff in (0,1):
            cols = _columns(notes,[i for i in ids if notes[i]["staffIndex"]==staff and i not in g])
            remaining = span-sum(_duration(notes[c[0]]) for c in cols)
            first = cols[0][0]
            if not staff:
                owner = first
                _require(len(cols[0])==1 and remaining==0 and _x(notes[owner])>_x(notes[g[-1]])
                         and _f(notes[owner]["pageY"])<_f(notes[g[-1]]["pageY"]))
                budget = _duration(notes[owner])*.2
            else:
                _require(0<=remaining<=span/2)
                _require(_x(notes[first])<_x(notes[g[0]]) if not remaining
                         else _x(notes[first])>_x(notes[owner]))
            for col in cols:
                length = _duration(notes[col[0]])
                for i in col:
                    check(i,remaining,length,delay=budget if i==owner else 0)
                remaining += length
        _require(budget/size>=1/32)
        for k,i in enumerate(g):
            check(i,k*budget/size,budget/size,owner,k,size)
        offset += span
    _eq(offset,page["totalBeats"])
