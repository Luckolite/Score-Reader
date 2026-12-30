# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""A contradictory flag on a shared stem can shift all following attacks."""

from copy import deepcopy
from pathlib import Path
from PIL import Image
import cv2
import numpy as np


def stem(src, page, chord):
    # Estimate local line spacing from diatonic steps and head centers.
    a, b = sorted(chord, key=lambda z: z[0]["y"])[:: len(chord) - 1]
    top, bot = a[0], b[0]
    steps = a[1]["staffStep"] - b[1]["staffStep"]
    if steps < 4:
        return False
    with Image.open(src) as im:
        if (
            im.width > 4096
            or im.height > im.width * 0.55
            or im.mode not in ("L", "RGB", "1")
            or im.getexif().get(274, 1) != 1
            or "transparency" in im.info
            or getattr(im, "n_frames", 1) != 1
        ):
            return False
    g = cv2.imdecode(np.frombuffer(Path(src).read_bytes(), np.uint8), 0)
    if g is None:
        return False
    h, w = g.shape
    if abs((w / h) / (page["width"] / page["height"]) - 1) > 0.01:
        return False
    x = np.median([e["x"] for e, _ in chord]) * w / page["width"]
    y = top["y"] * h / page["height"]
    z = bot["y"] * h / page["height"]
    s = 2 * (z - y) / steps
    if s < 7 or x < 2 * s or y < 3 * s or x + 3 * s >= w or z + s >= h:
        return False
    box = g[
        round(y - 2.5 * s) : round(z + 0.5 * s), round(x - 1.5 * s) : round(x + 2 * s)
    ]
    lo, hi = np.percentile(box, [5, 85])
    if hi - lo < 36:
        return False
    ink = box < (lo + hi) / 2
    start = round(0.95 * s)
    end = round(z - y + 2.4 * s)
    # Long single stem to right of every note, no opposing stem.
    rows = ink[start:end]
    vertical = cv2.dilate(rows.astype("uint8"), np.ones((1, 3), "uint8")).mean(axis=0)
    if (
        vertical[round(1.9 * s) : round(2.35 * s)].max() < 0.91
        or vertical[: round(1.1 * s)].max() > 0.84
    ):
        return False
    # Reject a genuine rightward flag at the top of that stem.
    tip = ink[: round(1.8 * s), round(2.4 * s) : round(3.1 * s)]
    return tip.mean() < 0.13


def candidate(p, m, staff, src):
    s = p["score"]
    grid = {}
    start = sum(p["measureBeats"][:m])
    for e in p["events"]:
        if (e["measureIndex"], e["staffIndex"]) != (m, staff):
            continue
        n = s["notes"][e["sourceNoteIndex"]]
        if (
            (n["measureIndex"], n["staffIndex"]) != (m, staff)
            or e.get("writtenPlacement")
            or (e["startBeat"] == start and e.get("tiedFromPrevious"))
            or e.get("durationFallback")
            or n["crossStaffBeam"]
            or n["tupletDivisor"] != 1
            or n["augmentationDots"]
            or n["leadingRestBeats"]
            or n["stemDirection"] != 1
            or n["visualSize"] != "FULL"
        ):
            return
        grid.setdefault(e["startBeat"] - start, []).append((e, n))
    if not grid or min(grid) != 0 or len(grid) != p["measureBeats"][m]:
        return
    rests = [
        r for r in s["rests"] if (r["measureIndex"], r["staffIndex"]) == (m, staff)
    ]
    if not rests or any(
        r["kind"] != "LITERAL" or r["durationBeats"] != 0.5 for r in rests
    ):
        return
    positions = []
    changes = []
    for beat, (time, chord) in enumerate(sorted(grid.items())):
        if len(chord) < 2 or np.ptp([e["x"] for e, _ in chord]) > 0.004 * p["width"]:
            return
        pos = np.mean([n["positionInMeasure"] for _, n in chord])
        positions.append(pos)
        durations = {e["durationBeats"] for e, _ in chord}
        pause = {n["followingRestBeats"] for _, n in chord}
        if len(pause) != 1 or pause.pop() not in (0, 0.5):
            return
        gap = chord[0][1]["followingRestBeats"]
        if durations != {1 - gap}:
            bad = [(e, n) for e, n in chord if e["durationBeats"] != 1]
            if (
                gap
                or changes
                or len(chord) < 3
                or len(bad) != 1
                or beat >= len(grid) - 1
            ):
                return
            e, n = bad[0]
            if (
                n["beamCount"] != 2
                or e["durationBeats"] != 0.25
                or any(
                    o["beamCount"] or o["unbeamedDurationBeats"] != 1
                    for _, o in chord
                    if o is not n
                )
            ):
                return
            ident = s["beamSource"]["noteOrigins"][e["sourceNoteIndex"]]
            if not ident or any(
                ident in col["members"]
                for group in s["beamSource"]["groups"]
                for col in group["columns"]
            ):
                return
            if not stem(src, p, chord):
                return
            changes.append((e, n))
    if not changes:
        return
    # Verify that the shift resolves a real tie whose attacks previously overlapped.
    bad_event = changes[0][0]
    anchor = grid[bad_event["startBeat"] - start]
    following = grid.get(bad_event["startBeat"] - start + 0.75, ())
    if not any(
        t.get("tiedFromPrevious") and t["midi"] == e["midi"] and e["durationBeats"] == 1
        for t, _ in following
        for e, _ in anchor
    ):
        return
    if not 0 < positions[0] < positions[-1] < 1 or any(
        r["positionInMeasure"] <= positions[0] for r in rests
    ):
        return
    if min(np.diff(positions)) < 0.5 * max(np.diff(positions)):
        return
    for i, (time, chord) in enumerate(sorted(grid.items())):
        after = sum(
            positions[i] < r["positionInMeasure"] < (positions + [1])[i + 1]
            for r in rests
        )
        if after * 0.5 != chord[0][1]["followingRestBeats"]:
            return
    onset = changes[0][0]["startBeat"] - start
    if any(
        time != beat - (0.25 if time > onset else 0)
        for beat, time in enumerate(sorted(grid))
    ):
        return
    return changes[0][0]["sourceNoteIndex"], {
        e["sourceNoteIndex"]: start + beat
        for beat, time in enumerate(sorted(grid))
        for e, n in grid[time]
    }


def _repair(doc, src):
    if len(doc["pages"]) != 1 or Path(src).suffix.lower() not in (
        ".png",
        ".jpg",
        ".jpeg",
    ):
        return
    p = doc["pages"][0]
    if (
        p.get("initialMeter") != [4, 4]
        or p.get("printedGrandStaff")
        or p.get("tablatureWarnings")
        or p["width"] > 4096
        or p["height"] > p["width"] * 0.55
    ):
        return
    s = p["score"]
    ctx = s["clockContextSource"]
    if (
        ctx["syncAnchors"]
        or ctx["voiceGroups"]
        or s["tremoloSource"]["pairs"]
        or s["openingPickup"]
        or len(s["meterChanges"]) > 1
    ):
        return
    events = p["events"]
    if len(events) != len(s["notes"]) or any(
        e["sourceNoteIndex"] != i or e["staffCount"] != 2 for i, e in enumerate(events)
    ):
        return
    suspects = {
        (e["measureIndex"], e["staffIndex"])
        for e in events
        if e["durationBeats"] == 0.25
        and s["notes"][e["sourceNoteIndex"]]["beamCount"] == 2
    }
    hits = []
    for m, i in suspects:
        if m < 0 or p["measureBeats"][m] != 4:
            continue
        result = candidate(p, m, i, src)
        if result:
            hits.append(result)
    if len(hits) != 1:
        return
    out = deepcopy(doc)
    page = out["pages"][0]
    index, starts = hits[0]
    # Preserve the immutable source observations and identity indices.
    page["score"]["notes"][index].update(beamCount=0, unbeamedDurationBeats=1.0)
    page["events"][index]["durationBeats"] = 1.0
    for i, time in starts.items():
        page["events"][i]["startBeat"] = time
    return out


def repair(doc, src):
    try:
        return _repair(doc, src)
    except (
        ValueError,
        KeyError,
        IndexError,
        TypeError,
        ZeroDivisionError,
        OSError,
        cv2.error,
    ):
        return None


def possible(xml):
    """Look for the exported split of a short flag from longer chord members."""
    import xml.etree.ElementTree as ET

    tree = xml if isinstance(xml, ET.ElementTree) else ET.parse(xml)
    root = tree.getroot()
    parts = root.findall("part")
    if len(parts) != 2:
        return False
    for part in parts:
        for m in part.findall("measure"):
            notes = [u for u in m.findall("note") if u.find("pitch") is not None]
            if len(notes) < 9 or not {"16th", "quarter", "eighth"} <= {
                u.findtext("type") for u in notes
            }:
                continue
            if len({u.findtext("voice") for u in notes}) < 2:
                continue
            if any(
                u.find("rest") is not None and u.findtext("type") == "eighth"
                for u in m.findall("note")
            ):
                return True
    return False
