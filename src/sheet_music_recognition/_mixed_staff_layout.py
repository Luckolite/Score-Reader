# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Resolve a hidden upper part within one continuously bound score."""

from collections import defaultdict
from statistics import median

from ._written_bars import written_successor
from .navigation import _bound_source_adjacent


def accompaniment(pages, system_breaks):
    """Accept a continuing lower pair before and after the upper part appears."""
    if not pages:
        return False
    for previous, following in zip(pages, pages[1:]):
        if not _bound_source_adjacent(previous, following) or not written_successor(previous, following):
            return False
    compact_gaps, expanded_gaps = [], []
    for page in pages:
        systems = _systems(page, system_breaks)
        if not systems:
            return False
        for count, gap in systems:
            if count == 2:
                compact_gaps.append(gap)
            else:
                if not compact_gaps:
                    return False
                expanded_gaps.append(gap)
    if not compact_gaps or len(expanded_gaps) < 2:
        return False
    typical = median(compact_gaps)
    return all(.6 * typical <= gap <= 1.65 * typical
               for gap in (*compact_gaps, *expanded_gaps))


def _systems(page, system_breaks):
    score = page.get('score', {})
    regions = score.get('measures', ())
    if (not regions or len(regions) != len(page.get('measureBeats', ()))
            or page.get('tablatureWarnings') or page.get('printedMeasureContinuations')):
        return []
    by_measure = defaultdict(list)
    for note in score.get('notes', ()):
        measure = note.get('measureIndex')
        if (type(measure) is not int or not 0 <= measure < len(regions)
                or note.get('crossStaffBeam') or note.get('kind', 'PITCHED') != 'PITCHED'):
            return []
        by_measure[measure].append(note)
    stops = [0, *sorted(system_breaks(score, len(regions))), len(regions)]
    systems = []
    counts_by_measure = []
    for left, right in zip(stops, stops[1:]):
        lanes = defaultdict(list)
        counts = set()
        for measure in range(left, right):
            for note in by_measure[measure]:
                index, count = note.get('staffIndex'), note.get('staffCount')
                if type(index) is not int or type(count) is not int or not 0 <= index < count:
                    return []
                counts.add(count)
                lanes[index].append(note)
        if len(counts) != 1:
            return []
        count = counts.pop()
        if (count not in (2, 3) or set(lanes) != set(range(count))
                or any(len(row) < 3 for row in lanes.values())):
            return []
        # A page-level brace can constrain a consistent roster. A different
        # pair on any page leaves the proposed document ownership ambiguous.
        pair = page.get('printedGrandStaff')
        if pair is not None and pair != dict(upperStaffIndex=count - 2,
                                            lowerStaffIndex=count - 1, staffCount=count):
            return []
        for index, row in lanes.items():
            allowed = (18, -1) if index == count - 1 else (30,)
            if any(note.get('clefBottomDiatonic') not in allowed
                   or type(note.get('pageY')) not in (int, float)
                   or not 0 <= note['pageY'] <= 1 for note in row):
                return []
        centers = [median(note['pageY'] for note in lanes[i]) for i in range(count)]
        gap = centers[-1] - centers[-2]
        if gap <= 0 or (count == 3 and centers[1] - centers[0] < 1.2 * gap):
            return []
        systems.append((count, gap))
        counts_by_measure.extend([count] * (right - left))
    for row in (*page.get('events', ()), *score.get('rests', ())):
        measure = row.get('measureIndex')
        if (type(measure) is not int or not 0 <= measure < len(regions)
                or row.get('staffCount') != counts_by_measure[measure]
                or type(row.get('staffIndex')) is not int
                or not 0 <= row['staffIndex'] < counts_by_measure[measure]):
            return []
    return systems


def physical_lane(row):
    staff = row.get('staffIndex', 0)
    return staff, row.get('staffCount', staff + 1)


def accompaniment_lane(row):
    staff, count = physical_lane(row)
    return (staff + 1, 3) if count == 2 else (staff, count)
