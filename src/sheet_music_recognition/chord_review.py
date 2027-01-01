# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Use written chord intervals to locate ambiguous ink, never to fill a missing pitch alone."""
from collections import defaultdict
from itertools import combinations

import numpy as np
from PIL import Image


def _shaft(gray, source, x, y, gap):
    for side in (-1, 1):
        columns = x + side * np.arange(round(.3 * gap), round(.84 * gap))
        rows = y - side * np.arange(round(1.7 * gap))
        line = np.ix_(rows, columns)
        if np.any(((gray[line] < 174) & (source[line] < 185)).mean(axis=0) > .70):
            return True
    return False


def _occupied(attacks, x, y, gap):
    horizontal, vertical = .85 * gap, .62 * gap
    for column, row, _, _ in attacks:
        if abs(column - x) < horizontal and abs(row - y) < vertical:
            return True
    return False


def _sites(page, gray, source, labels):
    height, width = gray.shape
    notes = page["score"]["notes"]
    lanes = defaultdict(list)
    for event in page["events"]:
        index = event.get("sourceNoteIndex")
        if not isinstance(index, int) or not 0 <= index < len(notes):
            continue
        note = notes[index]
        if note.get("visualSize") != "FULL" or note["crossStaffBeam"] or note["tupletDivisor"] != 1:
            continue
        lanes[event["measureIndex"], event["staffIndex"]].append((
            event["x"], event["y"], note["staffStep"], (event["startBeat"], event["durationBeats"])))
    for (measure, staff), attacks in lanes.items():
        if not 3 <= len(attacks) <= 36:
            continue
        by_step = None
        for upper, lower in combinations(attacks, 2):
            if upper[3] != lower[3]:
                continue
            if upper[1] > lower[1]:
                upper, lower = lower, upper
            steps = upper[2] - lower[2]
            if not 2 <= steps <= 4:
                continue
            gap = 2 * (lower[1] - upper[1]) / steps
            if not 10 <= gap <= 22 or abs(upper[0] - lower[0]) > .35 * gap:
                continue
            if by_step is None:
                # Build the index only when this lane has a usable chord.
                by_step = defaultdict(list)
                for attack in attacks:
                    by_step[attack[2]].append(attack)
            for anchor, model in ((upper, lower), (lower, upper)):
                for other in by_step[anchor[2]]:
                    if abs(other[0] - anchor[0]) < 1.55 * gap:
                        continue
                    x, y = round(other[0]), round(other[1] + model[1] - anchor[1])
                    if min(x, y, width - x, height - y) < 104:
                        continue
                    if _occupied(attacks, x, y, gap):
                        continue
                    radius = round(.31 * gap)
                    core = np.s_[y-radius:y+radius+1, x-radius:x+radius+1]
                    if (labels[core] == 5).mean() < .47:
                        continue
                    if ((source[core] < 188) & (gray[core] < 173)).mean() < .64:
                        continue
                    if _shaft(gray, source, x, y, gap):
                        yield measure, staff, x, y, model[2], gap


def _centered_head(mask, gap):
    # Flood only the component under the predicted center. Reaching the
    # window edge means the mark may continue into a beam or another head.
    if mask[20, 20] != 2:
        return None
    seen = np.zeros((41, 41), bool)
    stack = [(20, 20)]
    seen[20, 20] = True
    while stack:
        x, y = stack.pop()
        if x == 0 or x == 40 or y == 0 or y == 40:
            return None
        for v in range(y-1, y+2):
            for u in range(x-1, x+2):
                if not seen[v, u] and mask[v, u] == 2:
                    seen[v, u] = True
                    stack.append((u, v))
    ys, xs = np.nonzero(seen)
    if max(abs(xs.mean() - 20), abs(ys.mean() - 20)) > .25 * gap:
        return None
    if not .50 * gap <= np.ptp(ys) + 1 <= 1.26 * gap or not .55 * gap <= np.ptp(xs) + 1 <= 1.46 * gap:
        return None
    return seen


def _read(predict, source, x, y, gap):
    first = None
    for size in (160, 208):
        radius = size // 2
        crop = Image.fromarray(source[y-radius:y+radius, x-radius:x+radius])
        prediction = predict(np.array(crop.resize((320, 320), Image.Resampling.BILINEAR)))
        if prediction.shape != (320, 320) or prediction.dtype != np.uint8:
            raise ValueError("Invalid chord review prediction")
        mask = np.asarray(Image.fromarray(prediction).resize((size, size), Image.Resampling.NEAREST))
        head = _centered_head(mask[radius-20:radius+21, radius-20:radius+21], gap)
        if head is None:
            return None
        if first is None:
            first = head
        elif (first & head).sum() < .55 * max(first.sum(), head.sum()):
            return None
    return first


def review(reader, page, source, gray, labels):
    if ((page.get("height"), page.get("width")) != source.shape
            or not 1 <= len(page.get("events", ())) <= 4096
            or not page.get("score", {}).get("notes")):
        return None
    sites = []
    for site in _sites(page, gray, source, labels):
        m, staff, x, y, step, gap = site
        if any(abs(x-u) < .5 * gap and abs(y-v) < .5 * gap for _, _, u, v, _, _ in sites):
            continue
        sites.append(site)
        if len(sites) == 10:
            break
    if len(sites) < 2:
        return None
    worker = reader._new_review_worker()
    if worker.model_sha256 != reader.model_sha256:
        raise ValueError("The recognition model changed during chord review")
    patched = None
    supported = []
    for site in sites:
        _, _, x, y, _, gap = site
        head = _read(worker.predict, source, x, y, gap)
        if head is None:
            continue
        window = np.s_[y-20:y+21, x-20:x+21]
        if (labels[window][head] == 2).mean() > .2:
            continue
        if patched is None:
            patched = labels.copy()
        patched[window][head] = 2
        supported.append(site)
    return (patched, supported) if supported else None
