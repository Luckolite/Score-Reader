# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import cv2
import numpy as np


def runs(binary):
    inds = np.flatnonzero(binary)
    return (
        [] if not len(inds) else np.split(inds, np.flatnonzero(np.diff(inds) > 1) + 1)
    )


def detect(src):
    a = cv2.imread(str(src), 0)
    _, m = cv2.threshold(a, 0, 255, cv2.THRESH_BINARY_INV + cv2.THRESH_OTSU)
    rows = [float(np.median(x)) for x in runs((m > 0).mean(1) > 0.50)]
    if len(rows) != 10:
        return []
    steps = np.diff([rows[:5], rows[5:]], axis=-1)
    gap = float(np.median(steps))
    if gap < 6 or (abs(steps - gap) > 0.18 * gap).any():
        return []
    y0 = int(rows[4] + 0.27 * gap)
    y1 = int(rows[5] - 0.27 * gap)
    if y1 - y0 < 2.5 * gap:
        return []
    g = m[y0:y1, :]
    l = cv2.HoughLinesP(
        g,
        1,
        np.pi / 720,
        round(2.6 * gap),
        minLineLength=round(5 * gap),
        maxLineGap=round(gap * 0.14),
    )
    if l is None:
        return []
    spans = []
    for x, y, u, v in sorted(l.reshape(-1, 4).tolist(), key=lambda t: t[0] - t[2]):
        if u - x < 6 * gap or not 0.12 < abs((v - y) / (u - x)) < 0.65:
            continue
        if any(max(x, s["left"]) < min(u, s["right"]) for s in spans):
            continue
        xx = np.arange(max(0, x - int(gap * 0.5)), min(a.shape[1], u + int(gap * 0.5)))
        yy = np.rint(y0 + y + (xx - x) * (v - y) / (u - x)).astype(int)
        valid = []
        for sign in (-1, 1):
            points = yy[:, None] + sign * np.arange(round(0.10 * gap), round(1.2 * gap))
            z = (m[points, xx[:, None]] > 0).mean(1)
            for t in runs(z > 0.94):
                if len(t) > 0.34 * gap:
                    continue
                valid.append((round(np.mean(xx[t])), sign))
        valid.sort()
        if len(valid) < 6 or min(sum(k == s for _, k in valid) for s in [-1, 1]) < 2:
            continue
        if sum(k != j for (_, k), (_, j) in zip(valid, valid[1:])) != 1:
            continue
        spacing = np.diff([c for c, _ in valid]) / gap
        if spacing.min() < 0.65 or spacing.max() > 3.7:
            continue
        spans.append(dict(left=x, right=u, space=gap, stems=valid))
    return spans
