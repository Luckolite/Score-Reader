# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Resolve a hidden upper part within one continuously bound score."""

from collections import defaultdict
from statistics import median

from ._written_bars import written_successor
from .beam_source import checked as checked_beams
from .clef_export import LAYOUT
from .navigation import _bound_source_adjacent


_BRACES = 'printedSystemBraces'
_EDGES = ('left', 'right', 'top', 'bottom')


def spread_boundary(page):
    """Recover only a registered leaf division with disjoint source columns."""
    layout = page.get('pageLayout')
    if not isinstance(layout, dict) or not page.get(_BRACES):
        return None
    try:
        regions = page['score']['measures']
        boxes = layout['analysisMeasureBoxes']
        division = layout['division']
        if len(layout['regions']) != 2 or len(boxes) != len(regions) or not 0 < division < 1:
            return None
        split = next((i for i, box in enumerate(boxes) if box['top'] >= division), None)
        if (not split or any(box['bottom'] > division for box in boxes[:split])
                or any(box['top'] < division for box in boxes[split:])
                or not any(row['firstMeasureIndex'] == split for row in page[_BRACES])
                or min(m['left'] for m in regions[split:]) - max(m['right'] for m in regions[:split]) < .02):
            return None
        return split
    except (KeyError, TypeError, ValueError):
        return None


def system_stops(page, system_breaks):
    score = page['score']
    size = len(score['measures'])
    breaks = system_breaks(score, size)
    split = spread_boundary(page)
    if split and split not in breaks:
        stops = [0, *sorted(breaks | {split}), size]
        if _braces(page, score['measures'], stops):
            return stops
    return [0, *sorted(breaks), size]


def _braces(page, regions, stops):
    """Match source witnesses to the exact printed systems they describe."""
    rows = page.get(_BRACES)
    if not isinstance(rows, list) or len(rows) != len(stops) - 1:
        return {}
    counts = {}
    for row, left, right in zip(rows, stops, stops[1:]):
        if not isinstance(row, dict):
            return {}
        first = row.get('firstMeasureIndex')
        length = row.get('measureCount')
        count = row.get('staffCount')
        opening = [regions[left].get(k) for k in _EDGES]
        closing = [regions[right-1].get(k) for k in _EDGES]
        if (type(first) is not int or type(length) is not int or type(count) is not int
                or (first, length) != (left, right-left) or count not in (2, 3)
                or not all(type(v) in (int, float) and 0 <= v <= 1 for v in opening + closing)
                or not (opening[0] < opening[1] and opening[2] < opening[3]
                        and closing[0] < closing[1] and closing[2] < closing[3])
                or row.get('openingBounds') != opening or row.get('closingBounds') != closing):
            return {}
        counts[left] = count
    return counts


def accompaniment(pages, system_breaks, *, require_braces=False):
    """Accept a continuing lower pair before and after the upper part appears."""
    if not pages:
        return False
    for previous, following in zip(pages, pages[1:]):
        if not _bound_source_adjacent(previous, following) or not written_successor(previous, following):
            return False
    compact_gaps, expanded_gaps = [], []
    all_proved = True
    expanded_first = False
    for page in pages:
        systems = _systems(page, system_breaks)
        if not systems:
            return False
        for count, gap, proved in systems:
            all_proved &= proved
            if count == 2:
                compact_gaps.append(gap)
            else:
                expanded_first |= not compact_gaps
                expanded_gaps.append(gap)
    if not expanded_gaps:
        return False
    if not compact_gaps:
        return require_braces and all_proved
    if all_proved or require_braces:
        return all_proved
    if expanded_first or len(expanded_gaps) < 2:
        return False
    if any(gap is None for gap in compact_gaps):
        return False
    typical = median(compact_gaps)
    return all(gap is not None and .6 * typical <= gap <= 1.65 * typical
               for gap in (*compact_gaps, *expanded_gaps))


def braced_page_seam(before, after):
    """Return the two edge rosters only when their original source pages agree."""
    from .staff_layout import system_breaks
    if not _bound_source_adjacent(before, after) or not written_successor(before, after):
        return None
    edges = []
    for page, index in ((before, -1), (after, 0)):
        score = page.get('score', {})
        regions = score.get('measures', ())
        if (not regions or len(regions) != len(page.get('measureBeats', ()))
                or page.get('tablatureWarnings') or page.get('printedMeasureContinuations')):
            return None
        stops = system_stops(page, system_breaks)
        counts = _braces(page, regions, stops)
        if not counts:
            return None
        count = counts[stops[:-1][index]]
        pair = page.get('printedGrandStaff')
        if pair is not None and pair != dict(upperStaffIndex=count - 2,
                                            lowerStaffIndex=count - 1, staffCount=count):
            return None
        edges.append(count)
    return tuple(edges) if set(edges) == {2, 3} else None


def _systems(page, system_breaks):
    score = page.get('score', {})
    regions = score.get('measures', ())
    if (not regions or len(regions) != len(page.get('measureBeats', ()))
            or page.get('tablatureWarnings')):
        return []
    by_measure = defaultdict(list)
    for note in score.get('notes', ()):
        measure = note.get('measureIndex')
        if (type(measure) is not int or not 0 <= measure < len(regions)
                or note.get('kind', 'PITCHED') != 'PITCHED'):
            return []
        by_measure[measure].append(note)
    stops = system_stops(page, system_breaks)
    braces = _braces(page, regions, stops)
    systems = []
    counts_by_measure = []
    proved_counts = []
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
        proof = braces.get(left)
        proved = proof is not None
        if proved:
            if counts - {proof}:
                return []
            count = proof
        elif len(counts) == 1:
            count = counts.pop()
        else:
            return []
        dense = len(lanes) == count and all(len(row) >= 3 for row in lanes.values())
        if count not in (2, 3) or not proved and not dense:
            return []
        # A page-level brace can constrain a consistent roster. A different
        # pair on any page leaves the proposed document ownership ambiguous.
        pair = page.get('printedGrandStaff')
        if pair is not None and pair != dict(upperStaffIndex=count - 2,
                                            lowerStaffIndex=count - 1, staffCount=count):
            return []
        for index, row in lanes.items():
            # Clef is a roster clue only when the printed staff pairing is unproved.
            allowed = (*LAYOUT, -1) if proved else (18, -1) if index == count - 1 else (30,)
            if any(type(note.get('clefBottomDiatonic')) is not int or note['clefBottomDiatonic'] not in allowed
                   or type(note.get('pageY')) not in (int, float)
                   or not 0 <= note['pageY'] <= 1 for note in row):
                return []
        centers = {i: median(note['pageY'] for note in row) for i, row in lanes.items()}
        ordered = [centers[i] for i in sorted(centers)]
        if any(a >= b for a, b in zip(ordered, ordered[1:])):
            return []
        gap = centers[count - 1] - centers[count - 2] if dense else None
        if not proved and count == 3 and centers[1] - centers[0] < 1.2 * gap:
            return []
        systems.append((count, gap, proved))
        counts_by_measure.extend([count] * (right - left))
        proved_counts.extend([count if proved else 0] * (right - left))
    # Legacy guides may omit source links. When present, do not transfer
    # a performance event to a different part than its written head.
    notes = score.get('notes', ())
    for event in page.get('events', ()):
        if 'sourceNoteIndex' not in event:
            continue
        owner = event['sourceNoteIndex']
        if (type(owner) is not int or not 0 <= owner < len(notes)
                or any(notes[owner].get(k) != event.get(k)
                       for k in ('measureIndex', 'staffCount', 'staffIndex'))):
            return []
    for row in (*page.get('events', ()), *score.get('rests', ())):
        measure = row.get('measureIndex')
        if (type(measure) is not int or not 0 <= measure < len(regions)
                or type(row.get('staffCount')) is not int or row['staffCount'] != counts_by_measure[measure]
                or type(row.get('staffIndex')) is not int
                or not 0 <= row['staffIndex'] < counts_by_measure[measure]):
            return []
    if not _compatible_continuations(page, regions, stops, proved_counts):
        return []
    if not _owned_crossings(score, proved_counts):
        return []
    return systems


def _compatible_continuations(page, regions, stops, proved_counts):
    joins = page.get('printedMeasureContinuations', [])
    if not isinstance(joins, list):
        return False
    starts = set(stops[1:-1])
    previous = -1
    for i in joins:
        if (type(i) is not int or i <= previous + 1 or i not in starts
                or not proved_counts[i] or proved_counts[i - 1] != proved_counts[i]
                or regions[i - 1].get('cadenceQuarterBeats') or regions[i].get('cadenceQuarterBeats')):
            return False
        previous = i
    return True


def _owned_crossings(score, proved_counts):
    notes = score.get('notes', ())
    marked = {i for i, note in enumerate(notes) if note.get('crossStaffBeam')}
    if not marked:
        return True
    try:
        source = checked_beams(score.get('beamSource'), len(notes))
    except ValueError:
        return False
    owners = defaultdict(list)
    for i, anchor in enumerate(source['noteOrigins']):
        if anchor is not None:
            owners[anchor['pageIndex'], anchor['noteIndex']].append(i)
    for group in source['groups']:
        members = set()
        bars = set()
        lanes = set()
        for column in group['columns']:
            column_lanes = set()
            for anchor in column['members']:
                found = owners[anchor['pageIndex'], anchor['noteIndex']]
                if len(found) != 1:
                    break
                i = found[0]
                note = notes[i]
                bar, lane = note['measureIndex'], note['staffIndex']
                count = proved_counts[bar]
                if not count or not count - 2 <= lane < count:
                    break
                column_lanes.add(lane)
                members.add(i)
                bars.add(bar)
            else:
                if len(column_lanes) == 1:
                    lanes.update(column_lanes)
                    continue
            break
        else:
            if len(bars) == 1 and len(lanes) == 2:
                marked.difference_update(members)
                if not marked:
                    return True
    return False


def physical_lane(row):
    staff = row.get('staffIndex', 0)
    return staff, row.get('staffCount', staff + 1)


def accompaniment_lane(row):
    staff, count = physical_lane(row)
    return (staff + 1, 3) if count == 2 else (staff, count)
