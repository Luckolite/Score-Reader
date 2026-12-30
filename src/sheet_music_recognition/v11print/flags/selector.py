# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Verify treble hollow heads recovered by removing tone normalization."""

import xml.etree.ElementTree as ET
import cv2
import numpy as np
from PIL import Image


def possible(xml):
    score = xml if isinstance(xml, ET.ElementTree) else ET.parse(xml)
    if len(score.findall("part")) != 1 or [
        c.text for c in score.findall(".//clef/sign")
    ] != ["G", "F"]:
        return False
    short = half = 0
    for m in score.findall("part/measure"):
        pitched = [u for u in m.findall("note") if u.find("pitch") is not None]
        short += any(
            u.findtext("staff") == "2"
            and u.findtext("type") == "32nd"
            and u.find("time-modification") is None
            for u in pitched
        )
        half += any(
            u.findtext("staff") == "1" and u.findtext("type") == "half" for u in pitched
        )
    return min(short, half) >= 2


def hollow(g, x, y, s):
    # A closed, approximately staff-space-sized counter near the head center.
    r = round(1.5 * s)
    x, y = round(x), round(y)
    if x < r or y < r or x + r >= g.shape[1] or y + r >= g.shape[0]:
        return False
    roi = g[y - r : y + r, x - r : x + r]
    if np.ptp(roi) < 30:
        return False
    _, b = cv2.threshold(roi, 0, 255, cv2.THRESH_BINARY + cv2.THRESH_OTSU)
    _, _, stats, cent = cv2.connectedComponentsWithStats(b)
    for (left, top, w, h, area), center in zip(stats[1:], cent[1:]):
        if (
            min(left, top) > 0
            and max(left + w, top + h) < 2 * r
            and 0.55 * s <= min(w, h) <= max(w, h) <= 1.25 * s
            and 0.23 * s * s <= area <= 0.8 * s * s
            and np.linalg.norm(center - r) < 0.42 * s
        ):
            return True
    return False


def recovered(g, q, added, lost):
    sx, sy = g.shape[1] / q["width"], g.shape[0] / q["height"]

    def upright(e):
        n = q["score"]["notes"][e["sourceNoteIndex"]]
        return (
            e["staffIndex"] == 0
            and e["durationBeats"] == 2
            and n["unbeamedDurationBeats"] == 2
            and not n["beamCount"]
            and n["stemDirection"] == 1
        )

    heads = [e for e in q["events"] if upright(e)]
    bars = set()
    for e in added:
        if not upright(e):
            continue
        for a in heads:
            if (
                a["measureIndex"] != e["measureIndex"]
                or a["startBeat"] != e["startBeat"]
            ):
                continue
            steps = abs(
                q["score"]["notes"][a["sourceNoteIndex"]]["staffStep"]
                - q["score"]["notes"][e["sourceNoteIndex"]]["staffStep"]
            )
            if steps < 3:
                continue
            s = 2 * abs(a["y"] - e["y"]) * sy / steps
            if not 8 <= s <= 52 or abs(a["x"] - e["x"]) * sx > 0.4 * s:
                continue
            if not hollow(g, e["x"] * sx, e["y"] * sy, s):
                continue
            # The rejected bass glyph lies in the accidental slot just before a
            # real open head. Its center does not contain a comparable counter.
            if not any(
                u["durationBeats"] == 0.125
                and u["measureIndex"] == e["measureIndex"]
                and not hollow(g, u["x"] * sx, u["y"] * sy, s)
                and any(
                    b["staffIndex"] == 1
                    and b["measureIndex"] == e["measureIndex"]
                    and b["durationBeats"] == 2
                    and 0.9 * s < (b["x"] - u["x"]) * sx < 2 * s
                    and abs(b["y"] - u["y"]) * sy < 0.6 * s
                    for b in q["events"]
                )
                for u in lost
            ):
                continue
            # The stem must continue along the right of both heads.
            x = round(min(a["x"], e["x"]) * sx)
            y, z = sorted([round(o["y"] * sy) for o in [e, a]])
            if y < 0 or z >= g.shape[0] or x < 0 or x + s >= g.shape[1]:
                continue
            roi = g[y:z, x + round(0.27 * s) : x + round(0.95 * s)]
            if np.ptp(roi) < 30:
                continue
            _, ink = cv2.threshold(roi, 0, 1, cv2.THRESH_BINARY_INV + cv2.THRESH_OTSU)
            if cv2.dilate(ink, np.ones((1, 3), "uint8")).mean(axis=0).max() >= 0.9:
                bars.add(e["measureIndex"])
                break
    return bars


def _choose(doc, alt, src):
    if len(doc["pages"]) != 1 or len(alt["pages"]) != 1:
        return False
    p, q = doc["pages"][0], alt["pages"][0]
    if not p.get("timingReviewMeasures") or p.get("printedGrandStaff") != dict(
        upperStaffIndex=0, lowerStaffIndex=1, staffCount=2
    ):
        return False
    if any(
        p[k] != q[k]
        for k in (
            "width",
            "height",
            "modelSha256",
            "initialKeyFifths",
            "initialMeter",
            "measureBeats",
            "printedGrandStaff",
        )
    ):
        return False
    if not set(q.get("timingReviewMeasures", [])) <= set(p["timingReviewMeasures"]):
        return False
    if any(p["score"][k] != q["score"][k] for k in ("meterChanges", "keyChanges")):
        return False
    if any(
        abs(m[k] - n[k]) > 0.01
        for m, n in zip(p["score"]["measures"], q["score"]["measures"], strict=True)
        for k in ("left", "right", "top", "bottom")
    ):
        return False
    eps = 0.005 * p["width"]
    seen = set()
    lost = []
    for e in p["events"]:
        choices = [
            (abs(e["x"] - a["x"]) + abs(e["y"] - a["y"]), i)
            for i, a in enumerate(q["events"])
            if i not in seen
            and a["measureIndex"] == e["measureIndex"]
            and a["staffIndex"] == e["staffIndex"]
            and abs(e["x"] - a["x"]) <= eps
            and abs(e["y"] - a["y"]) <= eps
        ]
        if not choices:
            lost.append(e)
        else:
            seen.add(min(choices)[1])
    if (
        len(seen) < 0.9 * len(p["events"])
        or len(q["events"]) > 1.25 * len(p["events"])
        or any(e["staffIndex"] != 1 for e in lost)
    ):
        return False
    removed = {
        e["measureIndex"]
        for e in lost
        if e["durationBeats"] == 0.125
        and p["score"]["notes"][e["sourceNoteIndex"]]["beamCount"] == 3
    }
    if len(removed) < 2 or any(e["durationBeats"] <= 0.125 for e in q["events"]):
        return False
    with Image.open(src) as im:
        if (
            im.width > 4096
            or im.height > 0.55 * im.width
            or im.mode not in ("L", "RGB")
            or im.getexif().get(274, 1) != 1
            or getattr(im, "n_frames", 1) != 1
            or "transparency" in im.info
            or abs(im.width * p["height"] / im.height - p["width"]) > 5
        ):
            return False
        g = np.asarray(im.convert("L"))
    added = [e for i, e in enumerate(q["events"]) if i not in seen]
    return len(removed & recovered(g, q, added, lost)) >= 2


def choose(doc, alt, src):
    try:
        return _choose(doc, alt, src)
    except (
        KeyError,
        TypeError,
        IndexError,
        ValueError,
        ZeroDivisionError,
        OSError,
        cv2.error,
    ):
        return False
