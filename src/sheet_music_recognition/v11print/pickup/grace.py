# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Recognize compact rising cross-staff runs before a sustained upper head."""

import copy
from collections import defaultdict
import xml.etree.ElementTree as ET
import numpy as np
import cv2
from .detect import detect
from sheet_music_recognition.clef_continuity import _pitch
from sheet_music_recognition import write_musicxml


def possible(xml):
    a = xml if isinstance(xml, ET.ElementTree) else ET.parse(xml)
    return (
        len(a.findall("part")) == 1
        and len(a.findall(".//measure")) >= 2
        and len(a.findall(".//note/pitch")) >= 14
        and not a.findall(".//grace")
        and {c.text for c in a.findall(".//clef/sign")} == {"G", "F"}
        and len(a.findall(".//note/beam")) >= 2
        and any(m.get("implicit") == "yes" for m in a.findall("part/measure"))
        and sum(
            all(
                sum(
                    n.findtext("staff") == staff and n.findtext("type") == "eighth"
                    for n in m.findall("note")
                    if n.find("pitch") is not None
                )
                >= 2
                for staff in ("1", "2")
            )
            for m in a.findall("part/measure")
        )
        >= 2
    )


def anchors(p, span, scale):
    s = p["score"]
    events = p["events"]
    notes = s["notes"]
    gap = span["space"]
    ids = []
    missing = []
    for x, k in span["stems"]:
        cand = [
            i
            for i, e in enumerate(events)
            if abs(e["x"] * scale - x) < 0.75 * gap and notes[i]["stemDirection"] == k
        ]
        if not cand:
            missing.append(x)
            continue
        if len(cand) != 1:
            return
        ids.extend(cand)
    if len(missing) > 1 or len(set(ids)) != len(ids) or len(ids) < 6:
        return
    if len({events[i]["measureIndex"] for i in ids}) != 1:
        return
    bar = events[ids[0]]["measureIndex"]
    if bar not in p.get("timingReviewMeasures", []):
        return
    if any(
        notes[i]["beamCount"] != 1
        or notes[i]["augmentationDots"]
        or notes[i]["tupletDivisor"] != 1
        or notes[i]["boundaryTies"]
        for i in ids
    ):
        return
    if any(
        (events[i]["y"] - events[j]["y"]) * scale < 0.4 * gap
        for i, j in zip(ids, ids[1:])
    ):
        return
    if notes[ids[0]]["stemDirection"] != 1 or notes[ids[-1]]["stemDirection"] != -1:
        return
    upper = [
        i
        for i, e in enumerate(events)
        if e["measureIndex"] == bar and e["staffIndex"] == 0 and i not in ids
    ]
    if not upper:
        return
    principal = min(upper, key=lambda i: events[i]["x"])
    if not 0.8 * gap < events[principal]["x"] * scale - span["right"] < 4 * gap:
        return
    if (
        sum(
            abs(events[i]["x"] - events[principal]["x"]) * scale < 0.6 * gap
            for i in upper
        )
        != 1
    ):
        return
    # The visually smaller notes ascend into an isolated principal.
    if (events[ids[-1]]["y"] - events[principal]["y"]) * scale < 0.6 * gap:
        return
    return bar, ids, principal, missing


def clock(p, bar, ids, owner):
    s = p["score"]
    events = p["events"]
    notes = s["notes"]
    total = p["measureBeats"][bar]
    start = sum(p["measureBeats"][:bar])
    if any(r["measureIndex"] == bar for r in s["rests"]):
        return False
    for staff in (0, 1):
        groups = defaultdict(list)
        for i, e in enumerate(events):
            if i not in ids and e["measureIndex"] == bar and e["staffIndex"] == staff:
                groups[e["startBeat"]].append(i)
        if not groups:
            return False
        columns = sorted(groups.values(), key=lambda c: events[c[0]]["x"])
        durations = []
        for c in columns:
            d = {events[i]["durationBeats"] for i in c}
            if len(d) != 1 or any(notes[i]["tupletDivisor"] != 1 for i in c):
                return False
            durations.append(d.pop())
        if staff == 0:
            if columns[0] != [owner]:
                return False
            remainder = total - sum(durations[1:])
            if not (
                remainder == durations[0]
                or notes[owner]["augmentationDots"] == 1
                and remainder == durations[0] * 2
                and notes[owner]["beamCount"] == 1
            ):
                return False
            if remainder != durations[0]:
                notes[owner].update(beamCount=0, unbeamedDurationBeats=remainder / 1.5)
                durations[0] = remainder
            offset = 0.0
        else:
            offset = total - sum(durations)
            if offset < 0 or offset > total / 2:
                return False
            early = events[columns[0][0]]["x"] < events[ids[0]]["x"]
            if (
                early
                and offset != 0
                or not early
                and (offset == 0 or events[columns[0][0]]["x"] <= events[owner]["x"])
            ):
                return False
        for c, dur in zip(columns, durations):
            for i in c:
                events[i].update(startBeat=start + offset, durationBeats=dur)
            offset += dur
    return True


def _repair(doc, src, raw):
    if len(doc["pages"]) != 1:
        return
    result = copy.deepcopy(doc)
    p = result["pages"][0]
    if not p.get("printedGrandStaff") or len(p.get("timingReviewMeasures") or []) < 2:
        return
    s = p["score"]
    events = p["events"]
    notes = s["notes"]
    if len(notes) != len(events) or any(
        e.get("sourceNoteIndex") != i
        or e.get("writtenPlacement")
        or e.get("tiedFromPrevious")
        or e["staffCount"] != 2
        or n["clefBottomDiatonic"] not in (18, 30)
        or n["articulations"] & 32768
        for i, (e, n) in enumerate(zip(events, notes))
    ):
        return
    if src.suffix.lower() not in (".png", ".jpg", ".jpeg"):
        return
    spans = detect(src)
    if len(spans) < 2:
        return
    a = cv2.imread(str(src), 0)
    scale = a.shape[1] / p["width"]
    if abs(p["height"] * scale - a.shape[0]) > 1.5:
        return
    found = [anchors(p, sp, scale) for sp in spans]
    if any(x is None for x in found) or len({x[0] for x in found}) != len(found):
        return
    if raw is not None and len(raw["pages"]) == 1:
        octave(p, raw["pages"][0])
    if sum(len(x[3]) for x in found) > 1:
        return
    if not recover(p, a, scale, found, spans):
        return
    links = {}
    for bar, ids, owner, missing in found:
        if not clock(p, bar, ids, owner):
            return
        for k, i in enumerate(ids):
            links[i] = (owner, k, len(ids))
    for i, (e, n) in enumerate(zip(events, notes)):
        start = sum(p["measureBeats"][: e["measureIndex"]])
        owner, ordinal, count = links.get(i, (-1, -1, 0))
        e["writtenPlacement"] = dict(
            onsetBeats=(events[owner]["startBeat"] if count else e["startBeat"])
            - start,
            durationBeats=0.5 if count else e["durationBeats"],
            principalIndex=owner,
            ordinal=ordinal,
            afterGrace=False,
            stealPercent=20 / count if count else 0.0,
        )
        if count:
            n["articulations"] |= 32768
    for bar, ids, owner, _ in found:
        principal = events[owner]
        budget = principal["durationBeats"] * 0.2
        for k, i in enumerate(ids):
            events[i].update(
                startBeat=principal["startBeat"] + k * budget / len(ids),
                durationBeats=budget / len(ids),
            )
        principal["startBeat"] += budget
        principal["durationBeats"] -= budget
    p["crossStaffGrace"] = dict(unresolvedStems=sum(len(x[3]) for x in found))
    return result


def export(doc, dst):
    # Assign the principal voice for engraving, then restore the printed staff.
    render = copy.deepcopy(doc)
    p = render["pages"][0]
    display = []
    for i, (e, n) in enumerate(zip(p["events"], p["score"]["notes"])):
        link = e["writtenPlacement"]
        if link["principalIndex"] < 0:
            continue
        display.append(
            (e["measureIndex"], link["ordinal"], e["staffIndex"] + 1, e["midi"])
        )
        principal = p["events"][link["principalIndex"]]
        if e["staffIndex"] != principal["staffIndex"]:
            e["staffIndex"] = n["staffIndex"] = principal["staffIndex"]
            n["staffStep"] += n["clefBottomDiatonic"] - 30
            n["clefBottomDiatonic"] = 30
    write_musicxml(render, dst)
    data = dst.read_bytes()
    root = ET.fromstring(data)
    groups = [
        (k, n)
        for k, m in enumerate(root.findall("part/measure"))
        for n in m.findall("note")
        if n.find("grace") is not None
    ]
    if len(groups) != len(display):
        raise ValueError("Missing grace heads")
    for (bar, note), (expected, k, staff, midi) in zip(groups, sorted(display)):
        if bar != expected or note.find("staff") is None:
            raise ValueError("Lost grace anchor")
        pitch = note.find("pitch")
        actual = (
            (1 + int(pitch.findtext("octave"))) * 12
            + dict(C=0, D=2, E=4, F=5, G=7, A=9, B=11)[pitch.findtext("step")]
            + int(pitch.findtext("alter", "0"))
        )
        if actual != midi:
            raise ValueError("Pitch drift")
        note.find("staff").text = str(staff)
    dst.write_bytes(
        data[: data.index(b"<score-partwise")] + ET.tostring(root, encoding="utf-8")
    )


def verify_ledger(a, x, gap):
    # A compact head in the space above the last lower ledger.
    dark = cv2.threshold(a, 0, 255, cv2.THRESH_BINARY_INV + cv2.THRESH_OTSU)[1] > 0
    gap = float(gap)
    from .detect import runs

    width = round(4 * gap)
    if x < width or x + width >= a.shape[1]:
        return
    rows = [np.median(k) for k in runs(dark[:, x - width : x + width].mean(1) > 0.56)]
    if len(rows) < 10 or np.max(abs(np.diff(rows[5:10]) - gap)) > 0.2 * gap:
        return
    top = rows[5]
    # Count straight ledger strokes extending beyond both head edges.
    ledgers = []
    for step in range(1, 5):
        center = round(top - step * gap)
        if center < gap:
            return
        patch = dark[
            center - round(0.23 * gap) : center + round(0.23 * gap),
            x - round(1.12 * gap) : x + round(0.15 * gap),
        ]
        if not patch.size or sum(patch.mean(1) > 0.85) < 2:
            break
        ledgers.append(center)
    if len(ledgers) < 1:
        return
    step = 8 + len(ledgers) * 2 + 1
    y = round(top - (len(ledgers) + 0.5) * gap)
    band = dark[:, x - round(0.95 * gap) : x - round(0.12 * gap)].mean(1)
    centers = [
        r
        for r in runs(band > 0.55)
        if r[0] <= y <= r[-1] and 0.45 * gap < len(r) < 1.03 * gap
    ]
    if len(centers) != 1:
        return
    cy = round(np.mean(centers[0]))
    if abs(y - cy) > 0.34 * gap:
        return
    patch = a[
        cy - round(0.5 * gap) : cy + round(0.5 * gap),
        x - round(1.05 * gap) : x + round(0.2 * gap),
    ]
    return step, cy, patch


def recover(p, a, scale, found, spans):
    """Require matching physical heads on consecutive runs before restoration."""
    s = p["score"]
    notes = s["notes"]
    events = p["events"]
    entries = []
    for (bar, ids, owner, missing), span in zip(found, spans):
        stems = span["stems"]
        where = max(k for k, (_, d) in enumerate(stems) if d == 1)
        x = stems[where][0]
        if missing and missing != [x]:
            return False
        entry = verify_ledger(a, x, span["space"])
        if entry is None:
            return False
        entries.append((bar, ids, missing, where, x, entry))
    if len(entries) != 2 or not any(r[2] for r in entries):
        return False
    dst, src = sorted(entries, key=lambda r: not bool(r[2]))
    j = src[1][src[3]]
    e, n = events[j], notes[j]
    step, y, img = src[-1]
    step2, y2, img2 = dst[-1]
    if (
        step != step2
        or img.shape != img2.shape
        or abs(e["y"] * scale - y) > span["space"] * 0.25
        or cv2.matchTemplate(img, img2, cv2.TM_CCOEFF_NORMED)[0, 0] < 0.78
        or n["writtenAccidental"] != 2
        or n["octaveShift"]
        or e.get("boundaryPitch") is not None
    ):
        return False
    if len(s["keyChanges"]) != 1 or s["keyChanges"][0]["measureIndex"] != 0:
        return False
    if n["staffIndex"] == 0:
        if n["staffStep"] >= 0 or n["stemDirection"] != 1:
            return False
        n.update(staffIndex=1, staffStep=step, clefBottomDiatonic=18)
        e.update(staffIndex=1, midi=_pitch(n, 18, s["keyChanges"][0]["fifths"]))
    elif n["staffStep"] != step:
        return False
    # A new image observation gets a new identity. The original slots stay fixed.
    ix = len(events)
    bar, ids, missing, k, x, _ = dst
    m = s["measures"][bar]
    px = e["x"] + (x - src[4]) / scale
    py = y2 / scale
    if not events[ids[k - 1]]["x"] < px < events[ids[k]]["x"]:
        return False
    if any(abs(px - z["x"]) * scale < 0.4 * span["space"] for z in events):
        return False
    notes.append(
        dict(
            n,
            positionInMeasure=(px / p["width"] - m["left"]) / (m["right"] - m["left"]),
            pageY=py / p["height"],
            measureIndex=bar,
            articulations=0,
        )
    )
    events.append(dict(e, x=px, y=py, sourceNoteIndex=ix, measureIndex=bar))
    for field in ("slurSource", "tremoloSource", "beamSource"):
        s[field]["noteOrigins"].append(None)
    s["clockContextSource"]["noteCount"] += 1
    ids.insert(k, ix)
    missing.clear()
    return True


def octave(p, other):
    """Only restore an octave independently present at the preceding attack and on raw pixels."""
    if any(
        p.get(k) != other.get(k)
        for k in (
            "width",
            "height",
            "measureBeats",
            "printedGrandStaff",
            "initialMeter",
        )
    ):
        return
    s = p["score"]
    if s["keyChanges"] != other["score"]["keyChanges"]:
        return
    events = p["events"]
    notes = s["notes"]

    def chord(page):
        ev = page["events"]
        bar = len(page["measureBeats"]) - 1
        lane = [
            i
            for i, z in enumerate(ev)
            if z["measureIndex"] == bar and z["staffIndex"] == 1
        ]
        if len(lane) < 3:
            return [], []
        last = max(ev[i]["x"] for i in lane)
        width = p["width"] * 0.006
        a = [i for i in lane if last - ev[i]["x"] < width]
        left = [i for i in lane if i not in a]
        if not left:
            return [], []
        return a, [
            i for i in left if max(ev[j]["x"] for j in left) - ev[i]["x"] < width
        ]

    a, b = chord(p)
    c, d = chord(other)
    if (len(a), len(b), len(c), len(d)) != (1, 2, 2, 2):
        return
    midi = lambda page, indices: sorted(page["events"][i]["midi"] for i in indices)
    pair = midi(p, b)
    if pair[1] - pair[0] != 12 or pair != midi(other, c) or pair != midi(other, d):
        return
    i = a[0]
    original = events[i]
    mate, extra = sorted(c, key=lambda k: abs(other["events"][k]["y"] - original["y"]))
    anchor = other["events"][mate]
    e = other["events"][extra]
    n = other["score"]["notes"][extra]
    if (
        anchor["midi"] != original["midi"]
        or abs(original["x"] - anchor["x"]) > 5
        or abs(original["y"] - anchor["y"]) > 5
        or original["durationBeats"] != e["durationBeats"]
        or e["startBeat"] != anchor["startBeat"]
        or n["writtenAccidental"] != 2
        or n["articulations"]
        or e.get("tiedFromPrevious")
        or n["boundaryTies"]
        or n["stemDirection"] != notes[i]["stemDirection"]
        or n["beamCount"]
        or n["unbeamedDurationBeats"] != notes[i]["unbeamedDurationBeats"]
    ):
        return
    new = dict(e, sourceNoteIndex=len(events), startBeat=original["startBeat"])
    events.append(new)
    notes.append(dict(n))
    for field in ("slurSource", "tremoloSource", "beamSource"):
        s[field]["noteOrigins"].append(None)
    s["clockContextSource"]["noteCount"] += 1
    return True


def repair(doc, src, raw=None):
    try:
        return _repair(doc, src, raw)
    except (
        ValueError,
        KeyError,
        TypeError,
        OSError,
        IndexError,
        ZeroDivisionError,
        cv2.error,
    ):
        return None
