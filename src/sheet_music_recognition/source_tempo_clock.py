# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Numeric tempo clocks from an existing, uniquely owned inline source caption."""
from collections import defaultdict
from itertools import accumulate
import math
import struct
from .technique_export import position


_FLOAT = struct.Struct('>f')
_BITS = struct.Struct('>I')


def _f32(value):
    return _FLOAT.unpack(_FLOAT.pack(value))[0]


def _ulp32(value):
    bits = _BITS.unpack(_FLOAT.pack(abs(value)))[0]
    return _FLOAT.unpack(_BITS.pack(bits + 1))[0] - abs(value)


# The scalar rules below also generate the Java clock. Geometry and meter are
# binary32 in the guide. Keep written onset and anchor times in binary64.
def _visual_x(left: float, right: float, fraction: float) -> float:
    return _f32(left + _f32(fraction * _f32(right - left)))


def _tolerance(x: float) -> float:
    return _ulp32(x) * 4


def _same_column(x: float, other: float, tolerance: float) -> bool:
    return abs(x - other) <= tolerance


def _at_anchor(anchor: float, beats: float, fraction: float) -> bool:
    return math.isfinite(anchor) and abs(anchor - _f32(beats * fraction)) <= 0.03125


def _owner_agrees(previous: float | None, onset: float, beats: float) -> bool:
    return math.isfinite(onset) and onset >= 0 and onset < beats and (previous is None or previous == onset)


def _project(onset: float, beats: float) -> float:
    return _f32(onset / beats)


_COLUMN_RADIUS = _f32(.018)


def _same_owner(head, target):
    # ExpressionColumns compares guide floats, even when JSON printed shorter decimals.
    if type(head) not in (int, float) or not 0 <= head <= 1:
        return False
    return abs(_f32(_f32(head) - target)) <= _COLUMN_RADIUS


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
    if not captions or not page.get('events'):
        for change in changes:
            yield change, None
        return
    from .performance import _ColumnIndex, _column_members
    columns = _ColumnIndex(page)
    starts = list(accumulate(page.get('measureBeats', ()), initial=0))
    by_bar = defaultdict(list)
    for change in changes:
        by_bar[change.get('measureIndex')].append(change)
    for change in changes:
        m = change.get('measureIndex')
        at = _onset(page, change, by_bar[m], captions[m], starts, columns, _column_members) if m in captions else None
        yield change, at


def _onset(page, tempo, changes, captions, starts, columns, _column_members):
    score, events = page.get('score', {}), page.get('events', [])
    notes, regions = score.get('notes', []), score.get('measures', [])
    m, p = tempo.get('measureIndex'), position(tempo.get('positionInMeasure'))
    beats = page.get('measureBeats', [])
    if (type(m) is not int or not 0 <= m < min(len(beats), len(regions)) or p is None
            or len(notes) != len(events) or type(beats[m]) not in (int, float)
            or not math.isfinite(beats[m]) or beats[m] <= 0):
        return None
    length = _f32(beats[m])
    left = position(regions[m].get('left'))
    right = position(regions[m].get('right'))
    if left is None or right is None or right <= left or length <= 0:
        return None
    x = _visual_x(left, right, p)
    tolerance = _tolerance(x)
    # The current change is always in this bar. A second matching record,
    # including a repeated reference to the very same object, is ambiguous.
    if len(changes) > 1:
        matched = False
        for other in changes:
            q = position(other.get('positionInMeasure'))
            if q is not None and _same_column(x, _visual_x(left, right, q), tolerance):
                if matched:
                    return None
                matched = True
    result, bar_start = None, starts[m]
    grace_principals = None
    for expression in captions:
        words = [e for e in expression.get('evidence', []) if e.get('sourceId') == 'printed-expression-word']
        if len(words) != 1:
            continue
        word = words[0]; visual = position(word.get('visualX'))
        if (word.get('staffIndex') != expression.get('staffIndex')
                or word.get('staffCount') != expression.get('staffCount')
                or visual is None or not _same_column(x, visual, tolerance)
                or not word.get('printedText', '').strip()):
            continue
        # A caption that points at a different instruction cannot veto the right one.
        anchor = expression.get('start')
        if anchor is not None and (anchor.get('measureIndex') != m
                                   or type(anchor.get('quarterBeatOffset')) not in (int, float)
                                   or not _at_anchor(anchor['quarterBeatOffset'], length, p)):
            continue
        owners = _column_members(expression, page, columns, matches_position=_same_owner)
        if not owners:
            continue
        at = original = None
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
                    or not bar_start <= start < bar_start + beats[m]):
                return None
            local = played = start - bar_start
            if 'writtenPlacement' in event:
                local = _written_onset(event['writtenPlacement'])
                if local is None:
                    return None
            if not _owner_agrees(at, local, length):
                return None
            at = local
            if anchor is None:
                # Only a validated prefix grace group explains a delayed
                # principal. Never use an arbitrary edit to prove eligibility.
                if played > local and not _at_anchor(played, length, p) and _at_anchor(local, length, p):
                    if grace_principals is None:
                        grace_principals = _prefix_principals(page)
                    if i in grace_principals:
                        played = local
                if not _owner_agrees(original, played, length):
                    return None
                original = played
        if anchor is None and not _at_anchor(original, length, p):
            continue
        if result is not None:
            return None
        result = at
    return result


def _prefix_principals(page):
    from . import grace_export
    from .musicxml_notation import ticks
    try:
        placements = grace_export.plan(page, ticks)
    except (KeyError, TypeError, ValueError):
        return set()
    return {p['principal'] for p in placements.values() if p['grace'] and not p['after']}


def _written_onset(placement):
    """Only a valid metrical placement may replace the exported event clock."""
    if (not isinstance(placement, dict)
            or any(type(placement.get(k)) is not int or placement[k] != -1
                   for k in ('principalIndex', 'ordinal'))
            or placement.get('afterGrace') is not False
            or type(placement.get('stealPercent')) not in (int, float) or placement['stealPercent'] != 0
            or type(placement.get('onsetBeats')) not in (int, float)
            or type(placement.get('durationBeats')) not in (int, float)
            or not math.isfinite(placement['durationBeats']) or placement['durationBeats'] <= 0):
        return None
    return placement['onsetBeats']


def rhythmic_changes(page):
    result = []
    for change, at in timed_changes(page):
        if at is not None:
            beats = _f32(page['measureBeats'][change['measureIndex']])
            change = dict(change, positionInMeasure=_project(at, beats))
        result.append(change)
    return result
