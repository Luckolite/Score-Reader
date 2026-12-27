# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Verify a printed bass clef using the paired key signatures and clef marks."""

import numpy as np
import cv2


def header(gray):
    h, w = gray.shape
    if h > 0.55 * w or h < 128:
        return
    kernel = np.ones((max(9, h // 18), 1), np.uint8)
    a = cv2.morphologyEx(gray, cv2.MORPH_CLOSE, kernel).astype("f") - gray
    # Coherent line ridges outweigh isolated horizontal text or border marks.
    # Fit both identical five-line combs in the header region.
    signal = a[:, : w // 3].mean(axis=1)
    candidates = []
    for step in np.arange(max(5, h / 60), min(65, h / 15), 0.25):
        offsets = np.rint(step * np.arange(5)).astype(int)
        top = np.arange(h - offsets[-1])
        hits = signal[top[:, None] + offsets]
        strength = hits.mean(1) + hits.min(1)
        strength[hits.min(1) < 10] = 0
        first = int(strength.argmax())
        if not strength[first]:
            continue
        peak = strength[first]
        strength[abs(top - first) < 7 * step] = 0
        second = int(strength.argmax())
        if strength[second] > 0:
            candidates.append((peak + strength[second], step, sorted((first, second))))
    if not candidates:
        return
    _, gap, tops = max(candidates)
    y, z = tops[0], round(tops[1] + 4 * gap)
    # A shared vertical rule must join both staves ahead of the clefs.
    left = gray[y:z, : w // 7].astype("f")
    paper = np.percentile(left, 85, axis=1, keepdims=True)
    darkness = (paper - left).clip(0)
    limit = np.percentile(darkness, 99)
    candidates = np.flatnonzero((darkness > limit * 0.4).mean(axis=0) > 0.76)
    if not len(candidates):
        return
    start = int(
        np.argmax(
            np.percentile(darkness[:, : int(candidates[0] + 1.5 * gap)], 15, axis=0)
        )
    )
    # Compare both headers on a common grid, 16 samples per space.
    dy, dx = np.mgrid[-32:104, :176].astype("f") * (gap / 16)
    panels = []
    for top in tops:
        region = cv2.remap(
            gray,
            start + dx,
            top + dy,
            cv2.INTER_LINEAR,
            borderMode=cv2.BORDER_REPLICATE,
        ).astype("f")
        ink = (np.percentile(region, 85, axis=1, keepdims=True) - region).clip(0)
        panels.append(np.minimum(1, ink / max(1, np.percentile(ink, 98))).astype("f"))
    return panels


def evidence(gray, key):
    panels = header(gray)
    if panels is None or not 2 <= key <= 7:
        return
    a, b = panels
    end = min(176, 58 + key * 17)
    upper = a[12:91, 58:end]

    def similarity(offset):
        lower = b[12 + offset : 91 + offset, 58:end]
        return float(cv2.matchTemplate(lower, upper, cv2.TM_CCOEFF_NORMED)[0, 0])

    same = max(map(similarity, range(-2, 3)))
    shifted = max(map(similarity, range(14, 19)))

    def marks(y, x):
        return float(b[y - 2 : y + 3, x - 2 : x + 3].mean())

    dots = max(min(marks(40, x), marks(56, x)) for x in range(45, 56))
    bulb = max((marks(44, x) + marks(52, x) + marks(48, x)) / 3 for x in range(11, 26))
    tail = float(b[21:30, 7:43].mean() + b[101:115, 7:43].mean())
    gtail = float(a[21:30, 7:43].mean() + a[101:115, 7:43].mean())
    return same, shifted, dots, bulb, tail, gtail


def verified(gray, key):
    values = evidence(gray, key)
    if values is None:
        return False
    same, shift, dots, bulb, tail, gtail = values
    return (
        shift > 0.50
        and shift - same > 0.20
        and dots > 0.30
        and bulb > 0.40
        and gtail > 0.12
        and tail < 0.65 * gtail
    )
