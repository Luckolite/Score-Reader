# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Reconcile a dense piano measure against its other staff and literal beams."""

from pathlib import Path
from collections import defaultdict
from copy import deepcopy
import numpy as np
import cv2
from PIL import Image
import xml.etree.ElementTree as ET


def possible(xml):
    tree = xml if isinstance(xml, ET.ElementTree) else ET.parse(xml)
    return any(
        len(m.findall("note/chord")) >= 12
        and not m.findall("note/time-modification")
        and {
            n.findtext("staff")
            for n in m.findall("note")
            if n.find("pitch") is not None
        }
        == {"1", "2"}
        for m in tree.findall(".//part/measure")
    )


def lanes(p, bar):
    result = []
    for staff in (0, 1):
        groups = defaultdict(list)
        for i, e in enumerate(p["events"]):
            if e["measureIndex"] == bar and e["staffIndex"] == staff:
                groups[e["startBeat"]].append(i)
        result.append([groups[x] for x in sorted(groups)])
    return result


def xs(p, cols):
    return np.array([np.median([p["events"][i]["x"] for i in col]) for col in cols])


def beam(gray, p, cols):
    x = xs(p, cols) * gray.shape[1] / p["width"]
    gap = np.median(np.diff(x))
    if gap < 14 or min(np.diff(x)) < 0.65 * gap:
        return
    # Locate compact horizontal bars above the heads with both end caps
    # and distinct vertical connections to each attack.
    y = min(p["events"][i]["y"] for c in cols for i in c) * gray.shape[0] / p["height"]
    ink = gray < 140
    start = max(0, round(y - 1.7 * gap))
    stop = round(y - 0.18 * gap)
    a, b = round(x[0] + 0.32 * gap), round(x[-1] - 0.05 * gap)
    if stop <= start or a >= b or b + gap * 0.5 >= gray.shape[1]:
        return
    thick = ink[start:stop, a:b].mean(axis=1) > 0.91
    runs = np.flatnonzero(np.diff(np.r_[0, thick, 0])).reshape(-1, 2)
    runs = [
        (i + start, j + start) for i, j in runs if 0.06 * gap <= j - i <= 0.23 * gap
    ]
    if len(runs) != 1:
        return
    i, j = runs[0]
    if (
        ink[i:j, round(x[0] - 0.24 * gap) : round(x[0] - 0.08 * gap)].mean() > 0.25
        or ink[i:j, round(x[-1] + 0.36 * gap) : round(x[-1] + 0.5 * gap)].mean() > 0.25
    ):
        return
    for center in x:
        vertical = gray[
            j : j + round(gap * 0.46), round(center) : round(center + 0.33 * gap)
        ]
        if not vertical.size or np.min(vertical.mean(axis=0)) > 218:
            return
    return True


def safe(page, cols):
    notes = page["score"]["notes"]
    return all(
        not n.get("crossStaffBeam")
        and n.get("visualSize") == "FULL"
        and n.get("tupletDivisor") == 1
        and not n.get("boundaryTies")
        and n["beamCount"] <= 2
        for c in cols
        for i in c
        if (n := notes[i])
    )


def assign(p, col, start, duration, subdivision=1):
    for index in col:
        e = p["events"][index]
        n = p["score"]["notes"][index]
        e.update(startBeat=start, durationBeats=duration, durationFallback=False)
        n.update(
            augmentationDots=0,
            beamCount=int(duration < 1),
            unbeamedDurationBeats=duration if duration >= 1 else 0.0,
            tupletDivisor=subdivision,
            tupletNormalNotes=2 if subdivision == 3 else 1,
        )


def resolve(p, bar, gray):
    s = p["score"]
    events = p["events"]
    notes = s["notes"]
    up, low = lanes(p, bar)
    length = p["measureBeats"][bar]
    start = sum(p["measureBeats"][:bar])
    if (
        length != int(length)
        or length < 3
        or len(up) < length + 2
        or len(low) < length
        or not safe(p, up + low)
        or any(r["measureIndex"] == bar for r in s["rests"])
        or any(len(c) > 8 for c in up + low)
        or np.median([len(c) for c in up + low]) < 3
    ):
        return
    a, b = xs(p, up), xs(p, low)
    unit = np.median(np.diff(a))
    if unit < 10 or min(np.diff(a)) < 0.6 * unit or min(np.diff(b)) < 0.6 * unit:
        return
    # Independent lower-staff attacks must already lie on the half-beat grid.
    low_on = np.array([events[c[0]]["startBeat"] - start for c in low])
    low_dur = np.diff(np.r_[low_on, length])
    if low_on[0] != 0 or not set(low_dur) <= {0.5, 1.0}:
        return
    supported = [
        sum(events[i]["durationBeats"] == d for i in c) for c, d in zip(low, low_dur)
    ]
    if min(supported) < 1 or sum(supported) < 0.75 * sum(map(len, low)):
        return
    unit = np.dot(b - b[0], low_on) / (2 * np.dot(low_on, low_on))
    if np.max(abs((b - b[0]) - 2 * unit * low_on)) > 0.55 * unit:
        return
    # Each upper attack on a whole beat must be supported by the other
    # staff or lie on a unique isolated quarter-note column.
    boundaries = []
    for t in range(int(length)):
        expected = b[low_on == t]
        xx = expected[0] if len(expected) else a[0] + 2 * unit * t
        idx = np.flatnonzero(abs(a - xx) < 0.28 * unit)
        if len(idx) != 1:
            return
        boundaries.append(int(idx[0]))
    if boundaries[0] != 0:
        return
    groups = [up[l:r] for l, r in zip(boundaries, boundaries[1:] + [len(up)])]
    if not any(len(g) == 3 for g in groups):
        return
    for t, g in enumerate(groups):
        if len(g) == 1:
            if (
                sum(notes[i]["unbeamedDurationBeats"] == 1 for i in g[0])
                <= len(g[0]) / 2
            ):
                return
        elif len(g) in (2, 3):
            if t not in low_on or not beam(gray, p, g):
                return
            if len(g) == 3 and (
                low_dur[list(low_on).index(t)] != 1 or min(map(len, g)) < 2
            ):
                return
        else:
            return
    source = s["beamSource"]
    for t, g in enumerate(groups):
        for j, c in enumerate(g):
            assign(p, c, start + t + j / len(g), 1 / len(g), 3 if len(g) == 3 else 1)
        if len(g) > 1:
            source["groups"].append(
                dict(
                    id=f"visible-{bar}-{t}",
                    columns=[
                        dict(members=[source["noteOrigins"][i] for i in c]) for c in g
                    ],
                    bridges=[1] * (len(g) - 1),
                    hooks=[],
                )
            )
    for c, t, d in zip(low, low_on, low_dur):
        assign(p, c, float(start + t), float(d))
    return True


def parallel(p, bar):
    """Align repeated simultaneous chords when one lane has fully resolved values."""
    s = p["score"]
    notes = s["notes"]
    events = p["events"]
    up, low = lanes(p, bar)
    if (
        len(up) != len(low)
        or len(up) < 6
        or not safe(p, up + low)
        or min(map(len, up + low)) < 2
    ):
        return
    if any(
        n["augmentationDots"] or n["tiedFromPrevious"]
        for c in up + low
        for i in c
        if (n := notes[i])
    ):
        return
    a, b = xs(p, up), xs(p, low)
    dx = np.diff((a + b) / 2)
    if min(dx) < 10 or max(abs(a - b)) > 0.2 * min(dx):
        return
    if any(
        events[c[0]]["startBeat"] != events[d[0]]["startBeat"] for c, d in zip(up, low)
    ):
        return
    duration = []
    for c, d in zip(up, low):
        choices = {events[i]["durationBeats"] for i in d}
        if len(choices) != 1:
            return
        value = choices.pop()
        if not any(events[i]["durationBeats"] == value for i in c):
            return
        if not all(notes[i]["beamCount"] == int(value == 0.5) for i in d):
            return
        duration.append(value)
    size = next(
        (
            k
            for k in range(2, len(low) // 2 + 1)
            if len(low) % k == 0 and duration[:k] * (len(low) // k) == duration
        ),
        None,
    )
    if not size:
        return
    # Long voice spans a cycle. In the other voice an initial literal rest
    # plus the short notes independently account for the same span.
    cycles = len(low) // size
    period = p["measureBeats"][bar] / cycles
    rest = period - sum(duration[1:size])
    if duration[0] != period or rest <= 0 or any(d >= period for d in duration[1:size]):
        return
    rests = [r for r in s["rests"] if r["measureIndex"] == bar]
    if len(rests) != cycles:
        return
    m = s["measures"][bar]
    starts = b[::size]
    for x, r in zip(starts, sorted(rests, key=lambda r: r["positionInMeasure"])):
        if r["kind"] != "LITERAL" or r["durationBeats"] != rest or r["staffIndex"] != 1:
            return
        point = (m["left"] + (m["right"] - m["left"]) * r["positionInMeasure"]) * p[
            "width"
        ]
        if abs(point - x) > 0.3 * min(dx):
            return
    start = sum(p["measureBeats"][:bar])
    edits = []
    for j, (c, d, value) in enumerate(zip(up, low, duration)):
        offset = j % size
        target = (
            start
            + period * (j // size)
            + (rest + sum(duration[1:offset]) if offset else 0)
        )
        if abs(target - events[c[0]]["startBeat"]) > 0.25:
            return
        if any(
            events[i]["startBeat"] != target or events[i]["durationBeats"] != value
            for i in c + d
        ):
            edits.append((c + d, target, value))
    if not edits:
        return
    for col, t, d in edits:
        assign(p, col, t, d)
    return True


def _repair(doc, src):
    if len(doc["pages"]) != 1 or Path(src).suffix.lower() not in (
        ".png",
        ".jpg",
        ".jpeg",
    ):
        return
    out = deepcopy(doc)
    p = out["pages"][0]
    if not p.get("printedGrandStaff"):
        return
    s = p["score"]
    source = s["beamSource"]
    events = p["events"]
    notes = s["notes"]
    if (
        s["clockContextSource"].get("voiceGroups")
        or s["clockContextSource"].get("syncAnchors")
        or s["tremoloSource"].get("pairs")
        or any("writtenPlacement" in e or "writtenMidi" in e for e in events)
        or source["groups"]
        or source["detachedColumns"]
        or len(events) != len(notes)
        or len(source["noteOrigins"]) != len(notes)
        or len(s["measures"]) != len(p["measureBeats"])
        or len({(o["pageIndex"], o["noteIndex"]) for o in source["noteOrigins"] if o})
        != len(notes)
    ):
        return
    if any(
        e.get("sourceNoteIndex") != i
        or e["staffCount"] != 2
        or any(n[k] != e[k] for k in ("measureIndex", "staffIndex", "staffCount"))
        for i, (e, n) in enumerate(zip(events, notes))
    ):
        return
    from .tone import prepare

    with Image.open(src) as im:
        if (
            im.width > 4096
            or im.height > im.width * 0.55
            or im.mode not in ("RGB", "L")
            or im.getexif().get(274, 1) != 1
            or "transparency" in im.info
            or getattr(im, "n_frames", 1) != 1
            or abs(im.height * p["width"] / im.width - p["height"]) > 1.1
        ):
            return
        gray = prepare(np.asarray(im.convert("L")))
    solved = [
        i
        for i in range(len(p["measureBeats"]))
        if i in (p.get("timingReviewMeasures") or []) and resolve(p, i, gray)
    ]
    for i in range(len(p["measureBeats"])):
        if i not in solved and parallel(p, i):
            solved.append(i)
    if not solved:
        return
    return out


def repair(doc, src):
    try:
        return _repair(doc, src)
    except (
        ValueError,
        KeyError,
        IndexError,
        TypeError,
        OSError,
        ZeroDivisionError,
        cv2.error,
    ):
        return None
