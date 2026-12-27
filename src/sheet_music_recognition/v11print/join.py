# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import cv2
import numpy as np


def joins(g):
    mask = (g < 150).astype("uint8")
    # Find a short ledger spanning the top of a hollow oval, with a broken stem on the right.
    lines = cv2.morphologyEx(mask, cv2.MORPH_OPEN, np.ones((1, 24), "uint8"))
    b = cv2.connectedComponentsWithStats(lines)[2]
    found = []
    for x, y, w, h, n in b:
        if not (
            26 <= w <= 60
            and 1 <= h <= 6
            and y >= w
            and y + w < len(g)
            and n > 0.5 * w * h
        ):
            continue
        # Estimate scale from the ledger width.
        area = mask[y : y + w, x : x + w]
        if area.shape != (w, w):
            continue
        stem = mask[y - w : y, x : x + w].mean(0)
        j = int(stem.argmax())
        if not (0.65 * w < j < 0.9 * w and stem[j] > 0.8):
            continue
        side = area[:, max(0, j - 3) : j + 3].max(1)
        missing = np.flatnonzero(side[: w // 3] == 0)
        if (
            len(missing) < 2
            or missing[-1] - missing[0] >= 0.2 * w
            or missing[0] < h - 1
        ):
            continue
        if side[w // 3 : w // 2].mean() < 0.6:
            continue
        if area[w // 4 : w // 2, 2 * w // 5 : 3 * w // 5].mean() > 0.2:
            continue
        if area[w // 2 : 2 * w // 3, w // 3 : 2 * w // 3].mean() < 0.24:
            continue
        if area[w // 4 : w // 2, w // 10 : w // 3].mean() < 0.13:
            continue
        found.append(
            (int(x + j), int(y + missing[0]), int(y + missing[-1]) + 1, int(w))
        )
    return found
