# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Correct single-member register inversions and isolated false flags on held chords."""

import xml.etree.ElementTree as ET
from copy import deepcopy
from pathlib import Path
from .common import columns, clean, mask, heads, page, errors, grouped


def possible(xml):
    root = xml if isinstance(xml, ET.ElementTree) else ET.parse(xml)
    if len(root.findall("part")) != 1:
        return False
    if any(
        o.get("size") == "15" and o.get("type") == "down"
        for o in root.findall(".//octave-shift")
    ):
        return True
    return any(
        t.findtext("beats") == "3" and t.findtext("beat-type") == "8"
        for t in root.findall(".//time")
    ) and any(
        len(m.findall("note/dot")) >= 6
        and any(n.findtext("type") == "eighth" for n in m.findall("note"))
        for m in root.findall("part/measure")
    )


def inversion(p, ink):
    ns = p["score"]["notes"]
    ev = p["events"]
    shifted = [
        i for i, n in enumerate(ns) if n["octaveShift"] or ev[i].get("octaveShift")
    ]
    if len(shifted) != 1:
        return
    i = shifted[0]
    n = ns[i]
    if (
        n["octaveShift"] != 2
        or ev[i].get("octaveShift") != 2
        or n["staffIndex"] != 1
        or not ev[i]["clefInferred"]
        or n["tiedFromPrevious"]
    ):
        return
    cols = columns(p, n["measureIndex"], n["staffIndex"])
    if len(cols) != 2 or i not in cols[0]:
        return
    a, b = [sorted(c, key=lambda j: ns[j]["staffStep"]) for c in cols]
    if (
        len(a) < 3
        or len(a) != len(b)
        or a[0] != i
        or len({ns[j]["staffStep"] for j in a}) != len(a)
    ):
        return
    if any(
        not clean(ns[j])
        or ns[j]["writtenAccidental"] != 2
        or ns[j]["stemDirection"] != 1
        or not ev[j]["clefInferred"]
        or ev[j].get("writtenMidi") is not None
        or "boundaryPitch" in ev[j]
        for j in a + b
    ):
        return
    if any(u["noteIndex"] in a + b for u in p.get("printedAccidentals", [])):
        return
    if any(
        len({ev[j]["durationBeats"] for j in c}) != 1
        or max(ev[j]["x"] for j in c) - min(ev[j]["x"] for j in c) > 4
        for c in cols
    ):
        return
    if ev[i]["startBeat"] + ev[i]["durationBeats"] != ev[b[0]]["startBeat"] or ev[i][
        "midi"
    ] <= max(ev[j]["midi"] for j in a[1:]):
        return
    if any(
        not ns[v]["tiedFromPrevious"]
        or ns[u]["staffStep"] != ns[v]["staffStep"]
        or abs(ev[u]["y"] - ev[v]["y"]) > 4
        or ev[u]["midi"] - ev[v]["midi"] != (24 if u == i else 0)
        for u, v in zip(a, b)
    ):
        return
    if not heads(ink, [ev[j] for j in a + b]) or any(
        ev[u]["midi"] >= ev[v]["midi"] for u, v in zip(b, b[1:])
    ):
        return
    return i, ev[b[0]]["midi"]


def held(p, m, ink):
    s = p["score"]
    ns = s["notes"]
    ev = p["events"]
    if (
        m == 0
        or p["measureBeats"][m - 1 : m + 1] != [1.5, 1.5]
        or any(r["measureIndex"] in (m - 1, m) for r in s["rests"])
    ):
        return
    cols = []
    for k in (m - 1, m):
        for staff in (0, 1):
            blocks = columns(p, k, staff)
            if len(blocks) != 1 or len(blocks[0]) < 3:
                return
            col = sorted(blocks[0], key=lambda j: ns[j]["staffStep"])
            flagged = k == m and staff == 0
            for i in col:
                n = ns[i]
                if (
                    not clean(n)
                    or n["octaveShift"]
                    or n["augmentationDots"] != 1
                    or n["followingRestBeats"]
                    or n["stemDirection"] != 1
                    or n["beamCount"] != int(flagged)
                    or n["unbeamedDurationBeats"] != int(not flagged)
                    or ev[i]["startBeat"] != sum(p["measureBeats"][:k])
                    or ev[i]["durationBeats"] != (0.75 if flagged else 1.5)
                ):
                    return
            cols.append(col)
    for a, b in zip(cols[:2], cols[2:]):
        if len(a) != len(b) or any(
            ns[u]["staffStep"] != ns[v]["staffStep"]
            or ev[u]["midi"] != ev[v]["midi"]
            or abs(ev[u]["y"] - ev[v]["y"]) > 5
            for u, v in zip(a, b)
        ):
            return
    if grouped(s, cols[2]) or not heads(ink, [ev[j] for j in cols[2]]):
        return
    # Adjacent repeated upper chords should have equally bare stems.
    for col in (cols[0], cols[2]):
        x = round(sum(ev[i]["x"] for i in col) / len(col))
        y = round(min(ev[i]["y"] for i in col))
        h = ink[y - 75 : y - 15, x + 3 : x + 38]
        if (
            h.shape != (60, 35)
            or h[:, :9].sum(axis=0).max() < 33
            or h[:, 10:].sum(axis=0).max() > 16
        ):
            return
    return cols[2]


def repair(doc, src):
    try:
        p = page(doc)
        ns = p["score"]["notes"]
        if not any(
            n["octaveShift"] == 2
            or n["augmentationDots"]
            and n["beamCount"]
            and p["measureBeats"][n["measureIndex"]] == 1.5
            for n in ns
        ):
            return
        ink = mask(Path(src).read_bytes(), p)
        inv = inversion(p, ink)
        edits = [z for m in range(len(p["measureBeats"])) if (z := held(p, m, ink))]
        if not inv and not edits:
            return
        out = deepcopy(doc)
        q = out["pages"][0]
        if inv:
            j, midi = inv
            q["score"]["notes"][j]["octaveShift"] = 0
            q["events"][j].pop("octaveShift")
            q["events"][j]["midi"] = midi
        for col in edits:
            for i in col:
                q["score"]["notes"][i].update(beamCount=0, unbeamedDurationBeats=1.0)
                q["events"][i]["durationBeats"] = 1.5
        return out
    except errors:
        return None
