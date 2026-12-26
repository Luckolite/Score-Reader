# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Offline visual comparison of alternate single-staff engravings, using Pillow and NumPy.

Supply matching passage crops (straight, one staff each) in reading order.
Horizontal spacing and margins may differ. Distances are diagnostic evidence,
not probabilities. A nearer rendering cannot by itself establish correctness.
"""
import argparse
from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path

import numpy as np
from PIL import Image

BINS = 120  # Ten staff spaces at twelve samples per space.
MAX_GROUPS = 192


def groups(indices, seam=0):
    if len(indices):
        yield from np.split(indices, np.flatnonzero(np.diff(indices) > seam + 1) + 1)


def profile(image):
    """Find five rules, strip the rules, and describe successive ink islands."""
    gray = np.asarray(image.convert('L'))
    dark, light = np.percentile(gray, (.2, 90))
    if light - dark < 25:
        raise ValueError('insufficient contrast')
    ink = gray < (dark + light) / 2
    density = ink.sum(axis=1)
    peaks = list(groups(np.flatnonzero(density >= max(ink.shape[1] * .3, density.max() * .72))))
    if len(peaks) != 5:
        raise ValueError('expected one horizontal five-line staff')
    lines = np.array([p.mean() for p in peaks])
    gap = (lines[-1] - lines[0]) / 4
    if gap < 6 or np.max(np.abs(np.diff(lines) - gap)) > max(1., gap * .14):
        raise ValueError('irregular staff or inadequate resolution')
    if max(map(len, peaks)) > .35 * gap:
        raise ValueError('thick or sloped rules')
    # Preserve vertical strokes passing through each staff line.
    for p in peaks:
        if p[0] == 0 or p[-1] + 1 == len(ink):
            raise ValueError('cropped staff')
        ink[p] = ink[p[0] - 1] & ink[p[-1] + 1]
    rows = np.rint(lines[0] + (np.arange(BINS) / 12 - 3) * gap).astype(int)
    if rows.min() < 0 or rows.max() >= len(ink):
        raise ValueError('leave three staff spaces above and below the staff')
    band = ink[rows]
    # Long horizontal runs can represent beams in one engraving and
    # individual flags in another. Recover compact cores independently
    # of those connectors, preserving the original shaft alignment.
    cores = band.copy()
    for row in cores:
        for run in groups(np.flatnonzero(row)):
            if len(run) > 1.7 * gap:
                row[run] = False
    support = np.zeros_like(cores, dtype=np.int16)
    for offset in range(-3, 4):
        support[3:-3] += cores[3 + offset:BINS - 3 + offset]
    cores &= support >= 6
    vectors = []
    # A connecting beam often spans many columns. Split wide islands
    # at midpoints between vertical shafts instead of merging their notes.
    vertical = np.zeros(band.shape[1], int)
    longest = vertical.copy()
    for row in band:
        vertical = (vertical + 1) * row
        longest = np.maximum(longest, vertical)
    islands = []
    for cols in groups(np.flatnonzero(band.any(axis=0)), round(gap * .08)):
        anchors = [g.mean() for g in groups(cols[longest[cols] >= 22], round(.25 * gap))]
        cuts = [round((a + b) / 2) - cols[0] for a, b in zip(anchors, anchors[1:])
                if b - a > gap]
        islands.extend(np.split(np.arange(cols[0], cols[-1] + 1), cuts))
    for cols in islands:
        # Pool horizontally so exact outlines and horizontal typesetting may vary.
        v = band[:, cols[0]:cols[-1]+1].sum(axis=1) / gap
        if v.sum() < 1:
            continue
        v = np.convolve(np.minimum(v, 1.5), [.25, .5, .25], mode='same')
        core = cores[:, cols[0]:cols[-1]+1].sum(axis=1) / gap
        core = np.convolve(np.clip(core - .22, 0, 1.0), [.25, .5, .25], mode='same')
        vectors.append(np.concatenate([v, core * 4]))
    if not 3 <= len(vectors) <= MAX_GROUPS:
        raise ValueError('insufficient or excessive groups of ink')
    return np.array(vectors)


def distance(source, candidate):
    """Ordered one-to-one matching. Penalize both extra and missing groups."""
    # A normalized L1 distance retains pitch position as well as stroke mass.
    size = candidate.sum(axis=1)
    previous = np.arange(len(candidate) + 1, dtype=float)
    for i, vector in enumerate(source, 1):
        costs = np.abs(candidate - vector).sum(axis=1) / (size + vector.sum())
        current = np.empty_like(previous)
        current[0] = i
        for j, cost in enumerate(costs, 1):
            current[j] = min(previous[j - 1] + cost, current[j - 1] + 1, previous[j] + 1)
        previous = current
    return float(previous[-1] / max(len(source), len(candidate)))


def compare(source, candidates, margin=.01):
    if len(candidates) < 2 or not 0 <= margin <= 1:
        raise ValueError('provide two or more candidates and a margin in [0, 1]')
    scores = [distance(source, candidate) for candidate in candidates]
    first, second = np.argsort(scores)[:2]
    separation = scores[second] - scores[first]
    return dict(distances=scores, separation=separation,
                preferred_index=int(first) if separation > margin else None)


def read(path):
    data = path.read_bytes()
    with Image.open(BytesIO(data)) as im:
        if im.width * im.height > 16_000_000:
            raise ValueError('crop the passage to at most 16 million pixels')
        if im.mode in ('RGBA', 'LA') or 'transparency' in im.info:
            rgba = im.convert('RGBA')
            im = Image.alpha_composite(Image.new('RGBA', rgba.size, 'white'), rgba)
        result = profile(im)
    return result, dict(file=path.name, sha256=sha256(data).hexdigest(), groups=len(result))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path)
    parser.add_argument('candidates', nargs='+', type=Path)
    parser.add_argument('--margin', type=float, default=.01)
    args = parser.parse_args()
    try:
        source, info = read(args.source)
        vectors, metadata = zip(*(read(p) for p in args.candidates))
        result = compare(source, vectors, args.margin)
        result.update(source=info, candidates=metadata)
    except (OSError, ValueError) as error:
        result = dict(preferred_index=None, reason=str(error))
    print(json.dumps(result, allow_nan=False))


if __name__ == '__main__':
    main()
