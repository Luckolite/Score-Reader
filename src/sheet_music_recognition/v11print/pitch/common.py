# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Shared checks for single-page grand-staff proposals."""

from collections import defaultdict
import cv2
import numpy as np


def page(doc):
    (p,) = doc["pages"]
    s = p["score"]
    clock = s["clockContextSource"]
    if (
        p.get("timingReviewMeasures")
        or p["printedGrandStaff"]
        != {"upperStaffIndex": 0, "lowerStaffIndex": 1, "staffCount": 2}
        or s["openingPickup"]
        or s["tremoloSource"]["pairs"]
        or clock["voiceGroups"]
        or clock["syncAnchors"]
        or len(s["notes"]) != len(p["events"])
        or len(s["notes"]) != len(s["beamSource"]["noteOrigins"])
        or len(s["measures"]) != len(p["measureBeats"])
    ):
        raise ValueError("ambiguous layout")
    for i, (n, e) in enumerate(zip(s["notes"], p["events"])):
        if (
            e["sourceNoteIndex"] != i
            or any(n[k] != e[k] for k in ("measureIndex", "staffIndex", "staffCount"))
            or e.get("writtenPlacement")
            or e["durationFallback"]
        ):
            raise ValueError("nonuniform mapping")
    return p


def columns(p, m, staff):
    out = defaultdict(list)
    for i, e in enumerate(p["events"]):
        if e["measureIndex"] == m and e["staffIndex"] == staff:
            out[e["startBeat"]].append(i)
    return [out[key] for key in sorted(out)]


def clean(n):
    return not (
        n["boundaryTies"]
        or n["tupletDivisor"] != 1
        or n["tupletNormalNotes"] != 1
        or n["crossStaffBeam"]
        or n["visualSize"] != "FULL"
        or n["harmonicSemitones"]
        or n["leadingRestBeats"]
    )


def mask(data, p):
    gray = cv2.imdecode(np.frombuffer(data, dtype=np.uint8), cv2.IMREAD_GRAYSCALE)
    if (
        gray is None
        or abs(gray.shape[1] / gray.shape[0] * p["height"] / p["width"] - 1) > 0.005
    ):
        raise ValueError("incompatible image")
    im = cv2.resize(gray, (p["width"], p["height"]), interpolation=cv2.INTER_AREA)
    return (im < 0.83 * cv2.dilate(im, np.ones((23, 23), np.uint8))).astype(np.uint8)


def heads(ink, evs):
    for e in evs:
        x, y = round(e["x"]), round(e["y"])
        chip = ink[y - 5 : y + 5, x - 6 : x + 6]
        if chip.size != 120 or chip.mean() < 0.7:
            return False
    return True


def grouped(s, indices):
    b = s["beamSource"]
    origins = [b["noteOrigins"][i] for i in indices]
    return any(
        o in origins
        for col in b["detachedColumns"] + [c for g in b["groups"] for c in g["columns"]]
        for o in col["members"]
    )


errors = (
    ValueError,
    TypeError,
    IndexError,
    KeyError,
    OverflowError,
    OSError,
    ZeroDivisionError,
    cv2.error,
)
