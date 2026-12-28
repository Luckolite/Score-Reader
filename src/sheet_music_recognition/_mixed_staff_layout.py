# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Recover a stable output roster for a compact opening and a larger ensemble."""

from collections import defaultdict
from statistics import median


def opening_accompaniment(page, system_breaks):
    """Map the two-staff opening to the recurrent, closely spaced lower pair."""
    score = page.get('score', {})
    regions = score.get('measures', ())
    notes = score.get('notes', ())
    if not regions or not system_breaks or page.get('tablatureWarnings') or page.get('printedGrandStaff'):
        return False
    by_measure = defaultdict(list)
    for note in notes:
        measure = note.get('measureIndex')
        if (type(measure) is not int or not 0 <= measure < len(regions)
                or note.get('crossStaffBeam') or note.get('kind', 'PITCHED') != 'PITCHED'):
            return False
        by_measure[measure].append(note)
    stops = [0, *sorted(system_breaks), len(regions)]
    opening_gaps, expanded_gaps = [], []
    for left, right in zip(stops, stops[1:]):
        lanes = defaultdict(list)
        counts = set()
        for measure in range(left, right):
            for note in by_measure[measure]:
                index, count = note.get('staffIndex'), note.get('staffCount')
                if type(index) is not int or type(count) is not int or not 0 <= index < count:
                    return False
                counts.add(count)
                lanes[index].append(note)
        if len(counts) != 1:
            return False
        count = counts.pop()
        if (count not in (2, 3) or set(lanes) != set(range(count))
                or any(len(row) < 3 for row in lanes.values())
                or count == 2 and expanded_gaps):
            return False
        for index, row in lanes.items():
            allowed = (18, -1) if index == count - 1 else (30,)
            if any(note.get('clefBottomDiatonic') not in allowed
                   or type(note.get('pageY')) not in (int, float)
                   or not 0 <= note['pageY'] <= 1 for note in row):
                return False
        centers = [median(note['pageY'] for note in lanes[i]) for i in range(count)]
        gap = centers[-1] - centers[-2]
        if gap <= 0:
            return False
        if count == 2:
            opening_gaps.append(gap)
        else:
            if not opening_gaps or centers[1] - centers[0] < 1.2 * gap:
                return False
            expanded_gaps.append(gap)
    if not opening_gaps or len(expanded_gaps) < 2:
        return False
    typical = median(opening_gaps)
    return all(.6 * typical <= gap <= 1.65 * typical for gap in expanded_gaps)


def physical_lane(row):
    staff = row.get('staffIndex', 0)
    return staff, row.get('staffCount', staff + 1)


def accompaniment_lane(row):
    staff, count = physical_lane(row)
    return (staff + 1, 3) if count == 2 else (staff, count)
