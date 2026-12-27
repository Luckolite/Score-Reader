# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Offline geometry and timing probes only. Zero-based measure/staff internally."""

import cv2
import numpy as np
from collections import defaultdict, Counter


def columns(page, bar, staff):
    rows = defaultdict(list)
    for e in page["events"]:
        if e["measureIndex"] == bar and e["staffIndex"] == staff:
            rows[e["startBeat"]].append(e)
    return [rows[k] for k in sorted(rows)]


def center(c):
    return float(np.median([e["x"] for e in c]))


def members(c):
    return frozenset(e["sourceNoteIndex"] for e in c)


def clean(n):
    return not (
        n["crossStaffBeam"]
        or n["tiedFromPrevious"]
        or n["tupletDivisor"] != 1
        or n["visualSize"] != "FULL"
        or n["leadingRestBeats"]
    )


def regular(page, bar, staff):
    s = page["score"]
    notes = s["notes"]
    cols = columns(page, bar, staff)
    if len(cols) < 6 or len(cols) % 2 or len(cols) * 0.5 != page["measureBeats"][bar]:
        return
    if any(r["measureIndex"] == bar and r["staffIndex"] == staff for r in s["rests"]):
        return
    seq = [[notes[i] for i in members(c)] for c in cols]
    if any(
        not clean(n)
        or n["beamCount"] != 1
        or n["followingRestBeats"]
        or n["boundaryTies"]
        or n["augmentationDots"] not in (0, 1)
        for col in seq
        for n in col
    ):
        return
    if (
        len({n["stemDirection"] for col in seq for n in col}) != 1
        or not seq[0][0]["stemDirection"]
    ):
        return
    if sum(any(n["augmentationDots"] for n in col) for col in seq) != 1:
        return
    if any(len({n["augmentationDots"] for n in col}) != 1 for col in seq):
        return
    dx = np.diff([center(c) for c in cols])
    if dx.min() < 0.5 * np.median(dx) or dx.max() > 2.0 * np.median(dx):
        return
    # Explicit pair membership preferred; do not trust stale IDs.
    valid = set()
    for g in s.get("beamSource", {}).get("groups", []):
        if g["bridges"] == [1] and not g["hooks"] and len(g["columns"]) == 2:
            valid.add(
                tuple(
                    frozenset(m["noteIndex"] for m in c["members"])
                    for c in g["columns"]
                )
            )
    certified = all(
        (members(a), members(b)) in valid for a, b in zip(cols[::2], cols[1::2])
    )
    return dict(kind="beam", certified=certified, columns=cols)


def strokes(page, image, bar, staff):
    s = page["score"]
    notes = s["notes"]
    cols = columns(page, bar, staff)
    anchors = [c for c in cols if len(c) >= 4]
    if len(anchors) != 2 or len(cols) > 3 or page["measureBeats"][bar] != 3:
        return
    if any(
        not clean(notes[i])
        or notes[i]["beamCount"] not in (1, 2)
        or notes[i]["augmentationDots"]
        for c in anchors
        for i in members(c)
    ):
        return
    for c in anchors:
        count = Counter(notes[i]["beamCount"] for i in members(c))
        if count[2] and (count[2] > 1 or count[1] < 5 or len(cols) != 3):
            return
    if len(anchors[0]) != len(anchors[1]) or len(cols[0]) < 4 or len(cols[-1]) < 4:
        return
    if len(cols) == 3:
        if len(cols[1]) != 1:
            return
        n = notes[next(iter(members(cols[1])))]
        if n["stemDirection"] or not clean(n) or n["beamCount"] < 2:
            return
    w, h = page["width"], page["height"]
    x1, x2 = map(center, anchors)
    templates = []
    for r in s["rests"]:
        if (
            r["measureIndex"] == bar
            or r["staffIndex"] != staff
            or r["durationBeats"] != 0.5
            or r["kind"] != "LITERAL"
        ):
            continue
        m = s["measures"][r["measureIndex"]]
        x = round(w * (m["left"] + (m["right"] - m["left"]) * r["positionInMeasure"]))
        y = round(h * r["pageY"])
        templates.append((x, y, r["measureIndex"], r["pageHeight"] * h))
    if len(templates) < 4:
        return
    height = int(np.median([t[-1] for t in templates]))
    span = x2 - x1
    if not 3.3 * height < span < 6.5 * height:
        return
    hh = int(height * 0.46)
    hw = int(height * 0.34)
    im = cv2.resize(image, (w, h), interpolation=cv2.INTER_AREA)
    f = np.clip((cv2.blur(im, (41, 41)).astype("f") - im) / 65, 0, 1)
    # Split top and bottom rest rows at the dominant vertical gap.
    ys = sorted(t[1] for t in templates)
    gap = int(np.argmax(np.diff(ys)))
    if ys[gap + 1] - ys[gap] < 2 * height:
        return
    cut = (ys[gap] + ys[gap + 1]) / 2
    rows = [[t for t in templates if (t[1] < cut) == top] for top in [True, False]]
    peaks = []
    for row in rows:
        if len(row) < 2:
            return
        y0 = max(hh, min(t[1] for t in row) - height)
        y1 = min(h - hh, max(t[1] for t in row) + height)
        x0 = round(x1 + 0.18 * span)
        x3 = round(x2 - 0.18 * span)
        region = f[y0 - hh : y1 + hh + 1, x0 - hw : x3 + hw + 1]
        responses = []
        for x, y, j, _ in row:
            patch = f[y - hh : y + hh + 1, x - hw : x + hw + 1]
            if patch.shape != (2 * hh + 1, 2 * hw + 1):
                return
            mat = cv2.matchTemplate(region, patch, cv2.TM_CCOEFF_NORMED)
            responses.append(cv2.dilate(mat, np.ones((5, 5), np.uint8)))
        res = np.sort(np.stack(responses), axis=0)[-2]
        pair = []
        for lower, upper in [(0.20, 0.43), (0.53, 0.77)]:
            left_bound = round(x1 + span * lower) - x0
            r = round(x1 + span * upper) - x0
            _, strength, _, (u, v) = cv2.minMaxLoc(res[:, left_bound:r])
            pair.append((x0 + left_bound + u, y0 + v, round(strength, 3)))
        peaks.append(pair)
    paired = all(
        abs(a[0] - b[0]) < height * 0.32
        and min(a[2], b[2]) >= 0.65
        and max(a[2], b[2]) >= 0.85
        for a, b in zip(*peaks)
    )
    overlap = len(cols) == 2 or any(
        abs(cols[1][0]["x"] - x) < 0.38 * height
        and abs(cols[1][0]["y"] - y) < 0.61 * height
        for row in peaks
        for x, y, _ in row
    )
    return dict(
        kind="rests", certified=bool(paired and overlap), peaks=peaks, columns=anchors
    )
