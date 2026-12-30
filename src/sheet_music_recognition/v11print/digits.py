# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Conservative shape cues for repeated slanted tuplet numerals."""

import cv2
import numpy as np


def _tuplet_components(boxes):
    # OpenCV can report millions of specks. Filter in bounded strips while
    # keeping the component IDs needed to isolate each glyph in the mask.
    for offset in range(0, len(boxes), 16384):
        block = boxes[offset:offset + 16384]
        w, h, area = block[:, 2:].T
        candidates = (
            (h >= 10) & (h <= 54)
            & (w > 0.56 * h) & (w < 1.12 * h)
            & (area > 0.19 * w * h) & (area < 0.50 * w * h)
        )
        for index in np.flatnonzero(candidates):
            yield offset + int(index), block[index]


def numerals(gray):
    height, width = gray.shape
    # OpenCV treats some tiny one-column arrays as scalars in compare.
    mask = (cv2.compare(gray, 110, cv2.CMP_LT)
            if gray.dtype == np.uint8 and min(gray.shape) > 4
            else (gray < 110).astype("uint8"))
    _, labels, boxes, _ = cv2.connectedComponentsWithStats(mask)
    del mask
    candidates = []
    for i, (x, y, w, h, _) in _tuplet_components(boxes):
        # Five horizontal bands: top, shoulder, waist, bowl, foot.
        shape = cv2.resize(
            (labels[y : y + h, x : x + w] == i).astype("f"),
            (4, 5),
            interpolation=cv2.INTER_AREA,
        )
        top, shoulder, waist, bowl, foot = shape
        if (
            max(top[0], shoulder[0], waist[0]) > 0.12
            or waist[2] < 0.38
            or bowl[2] < 0.34
            or foot[0] + foot[1] < 0.4
        ):
            continue
        if (
            top[2] > 0.53
            and top[3] > 0.27
            and shoulder[1] > 0.38
            and shoulder[3] < 0.15
            and bowl[0] > 0.24
            and bowl[1] < 0.21
        ):
            digit = "5"
        elif (
            top[3] > 0.33
            and shoulder[3] > 0.52
            and shoulder[1] < 0.16
            and shoulder[2] < 0.26
            and bowl[1] < 0.19
            and foot[2] > 0.35
        ):
            digit = "3"
        else:
            continue
        candidates.append((digit, int(x), int(y), int(w), int(h)))
    from .fret_digits import frets

    out = frets(gray, labels, boxes)
    for digit, x, y, w, h in candidates:
        if not any(
            d == digit and abs(xx - x) > 2 * h and abs(h - hh) <= 0.18 * h
            for d, xx, yy, ww, hh in candidates
        ):
            continue
        pad = 0.22 * h
        out.append(
            dict(
                text=digit,
                left=max(0.0, (x - pad) / width),
                right=min(1.0, (x + w + pad) / width),
                top=max(0.0, (y - pad) / height),
                bottom=min(1.0, (y + h + pad) / height),
            )
        )
    return out
