# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Recognize oversized staff systems in the normal analysis raster."""

import numpy as np


def has_oversized_staff_system(gray):
    """Require coherent five-line groups before reducing an oversized score."""
    height, width = gray.shape
    if width != 2048:
        return False
    tall = height > 1120
    skipped = False
    previous = None
    run = 0
    straight, support = None, 0
    paired, matches = None, 0
    most = 0
    for left in range(64, width - 95, 128):
        coverage = np.sum(gray[:, left:left + 96] < 190, axis=1, dtype=np.uint8)
        dark_rows = np.flatnonzero(coverage >= 62)
        bands = np.split(dark_rows, np.flatnonzero(np.diff(dark_rows) > 1) + 1)
        lines = np.array([(band[0] + band[-1]) // 2 for band in bands if 1 <= len(band) <= 8])
        count = len(lines)
        most = max(most, count)
        valid = (15 <= count <= 60 and count % 5 == 0) if tall else count in (5, 10)
        if valid:
            staves = lines.reshape(-1, 5)
            gaps = np.diff(staves, axis=1)
            shortest = gaps.min()
            longest = gaps.max()
            even = shortest >= 30 and np.ptp(gaps, axis=1).max() <= 3
            regular = even and longest <= 44
            # Symbols can break a run of clear windows on a cropped system.
            # Require the same long straight rules across the interruptions.
            if not tall and even and longest <= 52:
                if count == 5:
                    if straight is None:
                        straight = lines
                    if np.max(np.abs(lines - straight)) <= 2:
                        support += 1
                elif (shortest >= 34 and longest - shortest <= 3
                      and lines[5] - lines[4] >= 2 * shortest
                      and lines[-1] - lines[0] >= height // 2):
                    if paired is None:
                        paired = lines
                    if np.max(np.abs(lines - paired)) <= 2:
                        matches += 1
            valid = regular and (tall or shortest >= 34)
            if tall:
                valid = (valid and lines[-1] - lines[0] >= height // 2
                         and np.all(staves[1:, 0] - staves[:-1, 4] >= 60))
        if not valid:
            # A barline or beam can interrupt one sample on a long page.
            if tall and run and not skipped:
                skipped = True
                continue
            previous, run, skipped = None, 0, False
            continue
        if previous is not None and len(previous) == count and np.max(np.abs(lines - previous)) <= 12:
            run += 1
        else:
            run, skipped = 1, False
        if run >= 7:
            return True
        previous = lines
    if matches >= 7 and most < 15:
        straight = paired
    elif support < 10 or (most >= 10 and np.diff(straight).max() > 44):
        return False
    # Islands of ink at the same height are insufficient. Every rule must
    # remain visible across the bulk of the original image.
    return all(np.count_nonzero(gray[y] < 190) * 4 >= width * 3 for y in straight)
