# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Anchor inference to printed ink without moving the source raster or its annotations."""

from typing import NamedTuple

import numpy as np

_TILE, _HALO, _GUTTER = 320, 64, 3
_INK, _QUIET = 235, 248
_MAX_PIXELS = 20_000_000


class ScanSegmentationFrame(NamedTuple):
    gray: np.ndarray
    left: int
    top: int

    def restore(self, labels, source_shape):
        if labels.shape != self.gray.shape:
            raise ValueError("Segmentation frame size differs")
        height, width = source_shape
        framed_height, framed_width = labels.shape
        x0, y0 = max(0, self.left), max(0, self.top)
        x1, y1 = min(width, self.left + framed_width), min(height, self.top + framed_height)
        result = np.zeros(source_shape, dtype=np.uint8)
        result[y0:y1, x0:x1] = labels[y0-self.top:y1-self.top, x0-self.left:x1-self.left]
        return result


def _quiet_outside(gray, left, top, right, bottom):
    gutters = (gray[:top], gray[bottom:], gray[top:bottom, :left], gray[top:bottom, right:])
    return all(part.size == 0 or part.min() >= _QUIET for part in gutters)


def prepare_scan_frame(gray):
    height, width = gray.shape
    if (min(height, width) < _TILE or gray.size > _MAX_PIXELS
            or not _quiet_outside(gray, _GUTTER, _GUTTER, width - _GUTTER, height - _GUTTER)):
        return None
    ink = gray < _INK
    rows = np.flatnonzero(ink.any(axis=1))
    if not rows.size:
        return None
    columns = np.flatnonzero(ink.any(axis=0))
    left, top = int(columns[0]) - _HALO, int(rows[0]) - _HALO
    framed_width = max(_TILE, int(columns[-1]) + 1 + _HALO - left)
    framed_height = max(_TILE, int(rows[-1]) + 1 + _HALO - top)
    if framed_width * framed_height > min(_MAX_PIXELS, gray.size * 108 // 100):
        return None
    if left == 0 and top == 0 and (framed_height, framed_width) == gray.shape:
        return None
    x0, y0 = max(0, left), max(0, top)
    x1, y1 = min(width, left + framed_width), min(height, top + framed_height)
    if not _quiet_outside(gray, x0, y0, x1, y1):
        return None
    framed = np.full((framed_height, framed_width), 255, dtype=np.uint8)
    framed[y0-top:y1-top, x0-left:x1-left] = gray[y0:y1, x0:x1]
    return ScanSegmentationFrame(framed, left, top)
