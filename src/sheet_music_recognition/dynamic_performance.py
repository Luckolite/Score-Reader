# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Project staff dynamics from retained note columns onto the performed preview clock."""
from bisect import bisect_left, bisect_right
from collections import defaultdict
from itertools import accumulate
import math

from .technique_export import position


def _columns(page, starts):
    """Index both staff-local columns and shared columns. Ambiguous owners veto the anchor."""
    notes = page.get('score', {}).get('notes', ())
    columns = defaultdict(dict)
    events = page['events']
    for i, note in enumerate(notes):
        event = events[i] if i < len(events) else {}
        bar, count, staff = (note.get(k) for k in ('measureIndex', 'staffCount', 'staffIndex'))
        pos = position(note.get('positionInMeasure'))
        if (pos is None or type(bar) is not int or not 0 <= bar < len(starts)-1
                or type(count) is not int or type(staff) is not int or not 0 <= staff < count):
            continue
        beat = event.get('startBeat')
        if (type(event.get('sourceNoteIndex')) is not int or event['sourceNoteIndex'] != i
                or bar != event.get('measureIndex') or count != event.get('staffCount')
                or staff != event.get('staffIndex') or type(beat) not in (int, float)
                or not starts[bar] <= beat < starts[bar+1] or event.get('durationFallback')):
            beat = None
        for owner in (staff, None):
            by_position = columns[bar, count, owner]
            if by_position.setdefault(pos, beat) != beat:
                by_position[pos] = None
    return {key: (sorted(values), values) for key, values in columns.items()}


def _anchor(columns, starts, bar, pos, count, staff):
    pos = position(pos)
    if type(bar) is not int or not 0 <= bar < len(starts)-1 or pos is None:
        return None
    if pos == 1:
        return starts[bar+1]
    xs, beats = columns.get((bar, count, staff), ((), {}))
    if pos in beats:
        return beats[pos]
    i = bisect_left(xs, pos)
    if not i:
        return starts[bar]
    left, right = xs[i-1], xs[i] if i < len(xs) else 1.
    a, b = beats[left], beats.get(right, starts[bar+1])
    if a is None or b is None or a > b:
        return None
    return a + (b-a)*(pos-left)/(right-left)


def _marks(pages, accompaniment=()):
    offset = 0.
    lanes = defaultdict(list)
    from .hairpin_continuation import links, word_arrivals
    previous = links(pages, accompaniment)
    arrivals = word_arrivals(pages, accompaniment)
    slots = {}
    for p, page in enumerate(pages):
        changes = page.get('score', {}).get('dynamicChanges', ())
        if changes:
            compact = accompaniment and accompaniment[p]
            # Keep optical anchors physical until the mark has been resolved.
            named = any(event.get('_logicalStaff', (0,))[0] == 4 for event in page['events'])
            starts = list(accumulate(page['measureBeats'], initial=0.))
            columns = _columns(page, starts)
            if compact:
                from .staff_layout import accompaniment_counts
                physical = accompaniment_counts(page)
            for index, row in enumerate(changes):
                if not isinstance(row, dict):
                    continue
                count, staff, direction, db = (row.get(k) for k in (
                    'staffCount', 'staffIndex', 'direction', 'decibels'))
                shared = row.get('sharedStaffs', False)
                timing = row.get('sharedTiming', shared)
                fixed = row.get('fixedTarget', False)
                if (type(count) is not int or type(staff) is not int or not 0 <= staff < count <= 16
                        or type(direction) is not int or direction not in (-1, 0, 1)
                        or type(db) not in (int, float) or not -24 <= db <= 9
                        or any(type(flag) is not bool for flag in (shared, timing, fixed))):
                    continue
                # Before the first attack is a legal anchor only on an existing row.
                if compact:
                    bar = row.get('measureIndex')
                    if type(bar) is not int or physical.get(bar) != count:
                        continue
                owner = None if shared or timing else staff
                start = _anchor(columns, starts, row.get('measureIndex'),
                                row.get('positionInMeasure'), count, owner)
                if start is None:
                    continue
                end = start
                if direction:
                    end = _anchor(columns, starts, row.get('endMeasureIndex'),
                                  row.get('endPosition'), count, owner)
                    if end is None or end <= start:
                        continue
                for target in range(count) if shared else (staff,):
                    lane = (3, target + 1) if compact and count == 2 else (count, target)
                    if named and count == 3:
                        lane = (4, target + 1)
                    marks = lanes[lane]
                    if arrivals and (p, index) in arrivals:
                        slot = slots.get((arrivals[p, index], lane))
                        if slot is not None:
                            marks[slot] = (marks[slot][0], offset+start, *marks[slot][2:])
                    if (previous or arrivals) and direction:
                        slot = slots.get((previous.get((p, index)), lane))
                        if slot is not None:
                            slots[(p, index), lane] = slot
                            marks[slot] = (marks[slot][0], offset+end, *marks[slot][2:])
                            continue
                        slots[(p, index), lane] = len(marks)
                    marks.append((offset+start, offset+end, direction, db, fixed))
        offset += page['totalBeats']
    return lanes


def _value(curve, beat):
    start, end, a, b = curve
    return b if beat >= end else a + (b-a)*(beat-start)/(end-start)


def _curves(marks):
    marks.sort(key=lambda row: (row[0], row[2] != 0))
    destinations = {start: db for start, _, direction, db, _ in marks if not direction}
    curves = []
    for start, end, direction, db, fixed in marks:
        if not direction:
            initial = (curves[-1][3] if curves and curves[-1][0] == curves[-1][1] == start
                       and curves[-1][3] > db else db)
        else:
            initial = _value(curves[-1], start) if curves else 0.
            if not fixed:
                target = destinations.get(end, initial)
                db = (target if (target-initial)*direction > 0
                      else max(-24, min(9, initial+6*direction)))
        curves.append((start, end, initial, db))
    return curves


def _runs(pages, route):
    """Collapse contiguous bars. Jumps restore the source level even before its first attack."""
    if not route:
        yield 0., sum(p['totalBeats'] for p in pages), 0.
        return
    starts = list(accumulate((b for page in pages for b in page['measureBeats']), initial=0.))
    left = right = at = None
    for visit in route:
        a, b = (starts[v['measureIndex']] + v['quarterBeatOffset'] for v in (visit['start'], visit['end']))
        if left is None or a != right or visit['performanceStartBeat'] != at + right-left:
            if left is not None:
                yield left, right, at
            left, at = a, visit['performanceStartBeat']
        right = b
    if left is not None:
        yield left, right, at


def _performed(start, end, a, b, clock):
    """On a flattened expressive route, a held fermata must not advance a crescendo."""
    if clock is None:
        yield start, end, a, b
        return
    first, last = clock.seconds(start, True), clock.seconds(end, False)
    if start == end or a == b:
        yield first*2, first*2, a, b
        return
    i, j = bisect_right(clock.hold_beats, start), bisect_left(clock.hold_beats, end)
    active = last-first-(clock.hold_prefix[j]-clock.hold_prefix[i])
    if active <= 0:
        return
    current, db = first, a
    for hold in sorted(set(clock.hold_beats[i:j])):
        stop = clock.seconds(hold, False)
        target = db + (b-a)*(stop-current)/active
        yield current*2, stop*2, db, target
        current, db = clock.seconds(hold, True), target
    yield current*2, last*2, db, b


def _source_curves(pages, accompaniment=()):
    """A disconnected excerpt has no evidence for the previous excerpt's settled gain."""
    from .navigation import source_pages_adjacent
    begin, offset = 0, 0.
    curves = defaultdict(list)
    for end in range(1, len(pages)+1):
        if end < len(pages) and source_pages_adjacent(pages[end-1], pages[end]):
            continue
        group = pages[begin:end]
        marks = _marks(group, accompaniment[begin:end])
        if begin == 0 and end == len(pages):
            return {lane: _curves(rows) for lane, rows in marks.items()}
        for lane, rows in marks.items():
            curves[lane].extend((offset+a, offset+b, start, stop)
                                for a, b, start, stop in _curves(rows))
        offset += sum(page['totalBeats'] for page in group)
        if end < len(pages):
            for lane in marks:
                curves[lane].append((offset, offset, 0., 0.))
        begin = end
    return curves


def _source_clock(pages, opening_bpm, expressive):
    """The route can skip part of a hairpin. Resolve its phase on the written clock."""
    from .performance import _PlaybackClock, _TEMPO_ONSET
    from .source_tempo_clock import timed_changes
    changes = []
    offset = 0.
    for page in pages:
        score = page.get('score', {})
        if expressive and any(mark['kind'] in _TEMPO_ONSET for mark in score.get('expressiveEvents', ())):
            return None
        if score.get('tempoChanges'):
            starts = list(accumulate(page['measureBeats'], initial=0.))
            for change, written in timed_changes(page):
                bar = change['measureIndex']
                at = page['measureBeats'][bar]*change['positionInMeasure'] if written is None else written
                changes.append((offset+starts[bar]+at, change['bpm']))
        offset += page['totalBeats']
    if not changes:
        return None
    changes.sort(key=lambda row: row[0])
    segments = []
    last, tempo = 0., opening_bpm
    for at, bpm in changes:
        if at > last:
            segments.append(dict(startBeat=last, endBeat=at, startBpm=tempo, endBpm=tempo))
        last, tempo = at, bpm
    if last < offset:
        segments.append(dict(startBeat=last, endBeat=offset, startBpm=tempo, endBpm=tempo))
    return _PlaybackClock(dict(openingBpm=opening_bpm, segments=segments, holds=[]))


def _cut_value(curve, beat, source_clock):
    first, last, a, b = curve
    if source_clock is None or not first < beat < last:
        return _value(curve, beat)
    start = source_clock.seconds(first, False)
    duration = source_clock.seconds(last, False) - start
    if duration <= 0:
        return _value(curve, beat)
    return a + (b-a)*(source_clock.seconds(beat, False) - start)/duration


def _project(pages, route, clock, opening_bpm=120, source_clock=None, accompaniment=()):
    runs = list(_runs(pages, route))
    if source_clock is None and route and any(mark.get('direction') for page in pages
                     for mark in page.get('score', {}).get('dynamicChanges', ()) if isinstance(mark, dict)):
        source_clock = _source_clock(pages, opening_bpm, clock is not None)
    for lane, curves in _source_curves(pages, accompaniment).items():
        starts = [c[0] for c in curves]
        for left, right, at in runs:
            i = bisect_left(starts, left)
            if i == len(starts) or starts[i] != left:
                i -= 1
            if i < 0:
                yield lane, next(_performed(at, at, 0., 0., clock))
                i = 0
            while i < len(curves) and starts[i] < right:
                curve = curves[i]
                begin = max(left, curve[0])
                limit = min(right, starts[i+1]) if i+1 < len(starts) else right
                stop = max(begin, min(limit, curve[1]))
                initial = curve[2] if curve[0] == curve[1] == begin else _cut_value(curve, begin, source_clock)
                target = _cut_value(curve, stop, source_clock)
                for row in _performed(at+(begin-left), at+(stop-left), initial, target, clock):
                    yield lane, row
                i += 1



def bind(source, played, expressive, opening_bpm=120, source_clocks=None, *, accompaniment_pages=()):
    """Capture gains before projected pages discard their source score and columns."""
    pages = source['pages']
    if not any(p.get('score', {}).get('dynamicChanges') for p in pages):
        if '_dynamicCurves' in played:
            played = played.copy()
            del played['_dynamicCurves']
        return played
    from .navigation import arrangement_ranges
    from .performance import _PlaybackClock
    groups = (arrangement_ranges(pages) if len(pages) > 1 and (
        expressive or played.get('navigationOccurrences')
        or any(p.get('score', {}).get('firstMeasureNumber', 0) > 0 for p in pages[1:]))
        else [dict(firstPage=0, pageAfterLast=len(pages))])
    visits = defaultdict(list)
    if not expressive:
        for occurrence in played.get('navigationOccurrences', ()):
            visits[occurrence.get('arrangementIndex', 0)].append(occurrence)
    result, offset = [], 0.
    for index, group in enumerate(groups):
        local = pages[group['firstPage']:group['pageAfterLast']]
        if expressive:
            evidence = played['expressivePerformance'][index]
            route = evidence.get('navigationOccurrences')
            clock = _PlaybackClock(evidence)
            length = played['pages'][index]['totalBeats']
        else:
            route, clock = visits[index], None
            length = route[-1]['performanceEndBeat'] if route else sum(p['totalBeats'] for p in local)
        used = set()
        source_clock = source_clocks[index] if expressive and source_clocks else None
        # Keep page ownership aligned through both route grouping and disconnected excerpts.
        accompaniment = (tuple(i in accompaniment_pages for i in range(group['firstPage'], group['pageAfterLast']))
                         if accompaniment_pages else ())
        for (count, staff), (start, end, a, b) in _project(local, route, clock, opening_bpm, source_clock, accompaniment):
            result.append((count, staff, offset+start, offset+end, a, b))
            used.add((count, staff))
            if len(result) > 1_000_000:
                raise ValueError('Dynamic projection exceeds preview capacity')
        offset += length
        if index+1 < len(groups):
            result.extend((count, staff, offset, offset, 0., 0.) for count, staff in sorted(used))
    return dict(played, _dynamicCurves=result)


class Lane:
    """Index levels in seconds using exactly the final quantized MIDI tempo map."""
    def __init__(self, curves, clock):
        self.seconds, self.tick, _ = clock.timing
        self.starts = []
        self.curves = []
        for i, (start, end, a, b) in enumerate(curves):
            first = self.seconds(start)
            # Preserve a packed loud attack before its quieter sustained level.
            if start == end and a > b and (i+1 == len(curves) or curves[i+1][0] > start):
                start = round(self.tick(first+.075))
                if i+1 < len(curves):
                    start = min(start, curves[i+1][0])
                end, first = start, self.seconds(start)
            self.starts.append(start)
            self.curves.append((first, self.seconds(end), a, b))

    def gain(self, tick):
        i = bisect_right(self.starts, tick)-1
        return 1. if i < 0 else 10**(_value(self.curves[i], self.seconds(tick))/40)

    def samples(self, start, end):
        """Sample only changing intervals, including exact breakpoints on sustained notes."""
        ticks = {start}
        for i in range(max(0, bisect_right(self.starts, start)-1), bisect_left(self.starts, end)):
            first, last, a, b = self.curves[i]
            if self.starts[i] >= start:
                ticks.add(self.starts[i])
            if first >= last or a == b or last <= self.seconds(start):
                continue
            stop = min(end-1, self.starts[i+1]-1) if i+1 < len(self.starts) else end-1
            lo, hi = max(first, self.seconds(start)), min(last, self.seconds(stop))
            if hi > lo:
                steps = min(128, max(1, math.ceil((hi-lo)*30)))
                ticks.update(round(self.tick(lo+(hi-lo)*k/steps)) for k in range(1, steps+1))
        return ticks


def timeline(document, clock):
    lanes = defaultdict(list)
    for count, staff, start, end, a, b in document.get('_dynamicCurves', ()):
        lanes[count, staff].append((round(start*clock.ppq), round(end*clock.ppq), a, b))
    return {key: Lane(rows, clock) for key, rows in lanes.items()}


def shape(lane, start, end, attack):
    ticks = lane.samples(start, end)
    if len(ticks) == 1:
        return None
    if attack is not None and attack['seconds'] > 0:
        for i in range(1, 7):
            tick = round(lane.tick(lane.seconds(start)+attack['seconds']*i/6))
            if tick < end:
                ticks.add(tick)
    points = []
    for tick in sorted(ticks):
        gain = lane.gain(tick)
        if attack is not None:
            fraction = (min(1., (lane.seconds(tick)-lane.seconds(start))/attack['seconds'])
                        if attack['seconds'] else 1.)
            gain *= attack['gain'] + (attack['settledGain']-attack['gain'])*fraction
        points.append((tick, gain))
    peak = max(value for _, value in points)
    if not peak or all(value == peak for _, value in points):
        return None
    controls = []
    for tick, gain in points:
        value = round(127*gain/peak)
        if not controls or value != controls[-1][1]:
            controls.append((tick, value))
    return peak, controls
