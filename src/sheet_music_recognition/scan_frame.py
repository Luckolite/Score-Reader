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


def _strip_bounds(gray):
    # Weak evidence is a coverage constraint, even when it cannot locate a rule.
    h, w = gray.shape
    ink = gray < _QUIET
    ys = np.flatnonzero(ink.any(axis=1))
    xs = np.flatnonzero(ink.any(axis=0))
    if len(ys) < 10 or len(xs) < 3 * _TILE:
        return None
    # Only one isolated, low-contrast corner sample can be set aside. Preserve
    # edge evidence, ink clusters, dark marks and anything near the written area.
    for end, neighbor in ((0, 1), (-1, -2)):
        y = ys[end]
        if abs(y - ys[neighbor]) <= _HALO or y < 16 or y >= h - 16:
            continue
        row = np.flatnonzero(ink[y])
        if len(row) != 1:
            continue
        x = row[0]
        if x < 16 or x >= w - 16 or gray[y, x] < 220:
            continue
        if x == xs[0] and xs[1] - x > _HALO:
            xs = xs[1:]
        elif x == xs[-1] and x - xs[-2] > _HALO:
            xs = xs[:-1]
        else:
            continue
        ys = ys[1:] if end == 0 else ys[:-1]
        break
    if np.any(np.diff(xs) > _HALO) or np.any(np.diff(ys) > _HALO):
        return None
    return int(xs[0]), int(ys[0]), int(xs[-1]) + 1, int(ys[-1]) + 1


def prepare_rule_strip(gray):
    """Keep short, ruled excerpts on one registered row of regular V4 tiles."""
    h, w = gray.shape
    if w < 1024 or h < 32 or h > w // 2 or gray.size > _MAX_PIXELS:
        return None
    if any(part.min() < 255 for part in (gray[:2], gray[-2:], gray[:, :2], gray[:, -2:])):
        return None
    bounds = _strip_bounds(gray)
    if bounds is None:
        return None
    x0, y0, x1, y1 = bounds
    ink = gray[y0:y1, x0:x1] < _INK
    ys = np.flatnonzero(ink.any(axis=1))
    xs = np.flatnonzero(ink.any(axis=0))
    if len(ys) < 10 or len(xs) < 3 * _TILE:
        return None
    x, y = x0 + int(xs[0]), y0 + int(ys[0])
    width, height = int(xs[-1] - xs[0]) + 1, int(ys[-1] - ys[0]) + 1
    margin, step = 24, 192
    if height + 2 * margin > _TILE or width < 4 * height:
        return None
    body = gray[y:y + height, x:x + width]
    rules = np.flatnonzero((body < 200).sum(axis=1) >= width * .55)
    if len(rules) < 5 or (np.diff(rules) > 1).sum() < 4:
        return None
    # Do not add a new column. Leave the original scale, coordinates and OCR intact.
    columns = (width + 2 * margin - _TILE + step - 1) // step
    if columns > (w - _TILE + step - 1) // step:
        return None
    span = _TILE + columns * step
    left, top = x - (span - width) // 2, y - (_TILE - height) // 2
    if left > x0 or top > y0 or left + span < x1 or top + _TILE < y1:
        return None
    if left == top == 0 and (_TILE, span) == gray.shape:
        return None
    out = np.full((_TILE, span), 255, np.uint8)
    l, t, r, b = max(0, left), max(0, top), min(w, left + span), min(h, top + _TILE)
    out[t-top:b-top, l-left:r-left] = gray[t:b, l:r]
    return ScanSegmentationFrame(out, left, top)
