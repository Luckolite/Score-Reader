# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Numeric tempo clocks from an existing, uniquely owned inline source caption."""
from collections import defaultdict
from itertools import accumulate
import math
import struct
from .technique_export import position


def _f32(value):
    return struct.unpack('>f', struct.pack('>f', value))[0]


def _visual(region, p):
    left, right = position(region.get('left')), position(region.get('right'))
    if left is None or right is None or right <= left:
        return None
    return _f32(left + _f32(p * _f32(right-left)))


def onset(page, tempo):
    """Only an existing numeric record may claim an inline caption."""
    return next((at for change, at in timed_changes(page) if change == tempo), None)


def timed_changes(page):
    """Resolve all numeric records once, preserving within-bar source order and unmatched values."""
    score = page.get('score', {})
    changes = score.get('tempoChanges', ())
    if not changes:
        return
    # A bar-end change and the next downbeat share a tick. Apply the earlier
    # measure first, keeping co-located changes in one bar in source order.
    if len(changes) > 1 and all(type(c.get('measureIndex')) is int for c in changes):
        changes = sorted(changes, key=lambda c: c['measureIndex'])
    # A visual X can recur on every system. The retained target identifies
    # the physical bar, including when the cached start anchor is absent.
    captions = defaultdict(list)
    for expression in score.get('expressiveEvents', ()):
        target = expression.get('targetEventId')
        if (expression.get('kind') != 'UNRESOLVED_DIRECTION'
                or expression.get('scope') not in ('SCORE', 'UNRESOLVED')
                or not isinstance(target, str) or not target.startswith('expression-column:')):
            continue
        try:
            measure = int(target.split(':', 2)[1])
        except ValueError:
            continue
        captions[measure].append(expression)
    if not captions:
        for change in changes:
            yield change, None
        return
    from .performance import _ColumnIndex
    columns = _ColumnIndex(page)
    starts = list(accumulate(page.get('measureBeats', ()), initial=0))
    by_bar = defaultdict(list)
    for change in changes:
        by_bar[change.get('measureIndex')].append(change)
    for change in changes:
        m = change.get('measureIndex')
        at = _onset(page, change, by_bar[m], captions[m], starts, columns) if m in captions else None
        yield change, at


def _onset(page, tempo, changes, captions, starts, columns):
    from .performance import _column_members
    score, events = page.get('score', {}), page.get('events', [])
    notes, regions = score.get('notes', []), score.get('measures', [])
    m, p = tempo.get('measureIndex'), position(tempo.get('positionInMeasure'))
    beats = page.get('measureBeats', [])
    if (type(m) is not int or not 0 <= m < min(len(beats), len(regions)) or p is None
            or len(notes) != len(events) or type(beats[m]) not in (int, float)
            or not math.isfinite(beats[m]) or beats[m] <= 0):
        return None
    x = _visual(regions[m], p)
    if x is None:
        return None
    bits = struct.unpack('>I', struct.pack('>f', x))[0]
    tolerance = (struct.unpack('>f', struct.pack('>I', bits+1))[0]-x)*4
    marks = [c for c in changes if (q := position(c.get('positionInMeasure'))) is not None
             and abs(_visual(regions[m], q)-x) <= tolerance]
    if len(marks) != 1:
        return None
    result, bar_start = None, starts[m]
    for expression in captions:
        words = [e for e in expression.get('evidence', []) if e.get('sourceId') == 'printed-expression-word']
        if len(words) != 1:
            continue
        word = words[0]; visual = position(word.get('visualX'))
        if (word.get('staffIndex') != expression.get('staffIndex')
                or word.get('staffCount') != expression.get('staffCount')
                or visual is None or abs(visual-x) > tolerance or not word.get('printedText', '').strip()):
            continue
        owners = _column_members(expression, page, columns)
        if not owners:
            continue
        at = None
        for i in owners:
            note, event = notes[i], events[i]
            start, duration = event.get('startBeat'), event.get('durationBeats')
            if (type(event.get('sourceNoteIndex')) is not int or event['sourceNoteIndex'] != i
                    or event.get('durationFallback') is not False or note.get('measureIndex') != m
                    or any(type(event.get(k)) is not int or event[k] != note.get(k)
                           for k in ('measureIndex', 'staffIndex', 'staffCount'))
                    or note.get('staffIndex') != expression.get('staffIndex')
                    or note.get('staffCount') != expression.get('staffCount')
                    or note.get('articulations', 0) & 32768
                    or type(start) not in (int, float) or type(duration) not in (int, float)
                    or not math.isfinite(start) or not math.isfinite(duration) or duration <= 0
                    or not bar_start <= start < bar_start + beats[m]
                    or at is not None and at != start-bar_start):
                return None
            at = start-bar_start
        anchor = expression.get('start')
        eligibility = at if anchor is None else anchor.get('quarterBeatOffset')
        if (anchor is not None and anchor.get('measureIndex') != m
                or type(eligibility) not in (int, float) or not math.isfinite(eligibility)
                or abs(eligibility-beats[m]*p) > 1/32):
            continue
        if result is not None:
            return None
        result = at
    return result


def rhythmic_changes(page):
    result = []
    for change, at in timed_changes(page):
        result.append(change if at is None else dict(change,
            positionInMeasure=_f32(at/page['measureBeats'][change['measureIndex']])))
    return result
