# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Bind written ornament neighbors and perform on the final playback clock."""
import math
from bisect import bisect_left

from .articulation_export import GRACE, source_flags
from .ornament_export import TRILL, TYPE_MASK
from .clef_export import LAYOUT
from .spelling_export import PRINTED_ACCIDENTALS, printed_accidentals
from .typed_events import event_kind
from .signature_context import openings


TURN, INVERTED_TURN = 2 << 5, 3 << 5
MORDENT, INVERTED_MORDENT = 4 << 5, 5 << 5
QUALIFIER = 1 << 8  # Delayed turn or long upper mordent.
NATURAL = (0, 2, 4, 5, 7, 9, 11)
SHARPS = (3, 0, 4, 1, 5, 2, 6)
FLATS = (6, 2, 5, 1, 4, 0, 3)


def _alter(letter, fifths):
    order = SHARPS if fifths > 0 else FLATS
    return (1 if fifths > 0 else -1) if letter in order[:abs(fifths)] else 0


def _neighbor_midi(event, source, fifths, direction, accidental):
    bottom = source.get('clefBottomDiatonic', -1)
    step = source.get('staffStep')
    if bottom == -1 and event.get('clefInferred') is True:
        bottom = 18 if source['staffCount'] > 1 and source['staffIndex'] > 0 else 30
    if (type(bottom) is not int or bottom < 0 or type(step) is not int
            or type(fifths) is not int or not -7 <= fifths <= 7):
        return None
    letter = (bottom + step) % 7
    neighbor = (letter + direction) % 7
    principal = source.get('writtenAccidental', 2)
    if principal not in (-2, -1, 0, 1, 2, 3):
        return None
    principal = _alter(letter, fifths) if principal == 2 else 2 if principal == 3 else principal
    if source['articulations'] & TYPE_MASK != TRILL:
        octave = (bottom + step) // 7 + source.get('octaveShift', 0)
        if (octave + 1) * 12 + NATURAL[letter] + principal != _written_pitch(source, event):
            return None  # Stale placement cannot identify a diatonic neighbor.
    if accidental is None:
        accidental = _alter(neighbor, fifths)
    steps = ((NATURAL[neighbor] - NATURAL[letter]) * direction) % 12
    pitch = event['midi'] + steps * direction + accidental - principal
    return pitch if 0 <= pitch <= 127 and pitch != event['midi'] else None


def _slot(note, event, offset):
    """Retained staff and diatonic register, including any explicit clef change."""
    bottom, step = note.get('clefBottomDiatonic'), note.get('staffStep')
    shift = note.get('octaveShift', 0)
    if (type(bottom) is not int or bottom not in LAYOUT or type(step) is not int
            or type(shift) is not int or event.get('clefInferred')
            or event.get('clefBottomDiatonic', bottom) != bottom
            or event.get('octaveShift', 0) != shift):
        return None
    return (note['measureIndex'], note['staffCount'], note['staffIndex'], bottom + step + 7 * shift + offset)


def _written_pitch(note, event):
    written = event.get('writtenMidi', event.get('midi'))
    # Paired tablature shifts the sound before ornaments are bound. Validate
    # the local mark against its original register, without aliasing tie owners.
    if event.get('_printedCapoSounding') and 'writtenMidi' not in event:
        shift = event.get('_printedCapoShift')
        if type(shift) is not int or not -12 <= shift <= 12 or type(written) is not int:
            return None
        written -= shift + note.get('harmonicSemitones', 0)
    return written


def _alterations(page, events, notes, owners):
    """Index earlier owned attacks once. Tied pitch carry is not a new accidental."""
    marks = printed_accidentals(page)
    bars = {notes[i].get('measureIndex') for i in owners}
    lanes = {}
    for i, (note, event) in enumerate(zip(notes, events)):
        if note.get('measureIndex') not in bars:
            continue
        value = note.get('writtenAccidental')
        position = note.get('positionInMeasure')
        if (type(value) is not int or value not in PRINTED_ACCIDENTALS
                or type(position) not in (int, float) or not math.isfinite(position)
                or type(event.get('sourceNoteIndex', i)) is not int or event.get('sourceNoteIndex', i) != i
                or event_kind(note) != 'PITCHED' or event_kind(event) != 'PITCHED'
                or any(field not in note or event.get(field) != note[field]
                       for field in ('measureIndex', 'staffCount', 'staffIndex'))
                or ((note.get('tiedFromPrevious') or event.get('tiedFromPrevious'))
                    and marks.get(i) != value)):
            continue
        slot = _slot(note, event, 0)
        if slot is None:
            continue
        alter = PRINTED_ACCIDENTALS[value][0]
        octave, letter = divmod(slot[-1], 7)
        if (octave + 1) * 12 + NATURAL[letter] + alter != _written_pitch(note, event):
            continue
        lanes.setdefault(slot, []).append((position, alter))
    for lane in lanes.values():
        lane.sort()
    return lanes


def bind(document):
    """Bind source-owned ornaments before score projection discards raw note identities."""
    key = document.get('initialKeyFifths', 0)
    pages = []
    for page, key, _ in openings(document['pages'], key, page_keys=True):
        score = page.get('score', {})
        notes = score.get('notes', ())
        changes = sorted({row['measureIndex']: row['fifths'] for row in score.get('keyChanges', ())}.items())
        events = list(page['events'])
        changed = False
        for index, event in enumerate(events):
            if '_trillUpperMidi' in event or '_writtenFigure' in event:
                events[index] = dict(event)
                events[index].pop('_trillUpperMidi', None)
                events[index].pop('_writtenFigure', None)
                changed = True
        owners = [index for index, note in enumerate(notes)
                  if type(note.get('articulations')) is int and note['articulations'] & TYPE_MASK in (TRILL, TURN, INVERTED_TURN, MORDENT, INVERTED_MORDENT)]
        if owners and len(notes) == len(events):
            lanes = None
            for index in owners:
                event, note = events[index], notes[index]
                flags = source_flags(page, index)
                if (not flags or event_kind(event) != 'PITCHED' or event.get('guitarEffect')
                        or event.get('tremoloBeats') or event.get('glissando') or event.get('grace')):
                    continue
                fifths = key
                for bar, value in changes:
                    if bar > note['measureIndex']:
                        break
                    fifths = value
                kind = flags & TYPE_MASK
                position = note.get('positionInMeasure')
                placed = type(position) in (float, int) and math.isfinite(position)
                if kind != TRILL and (flags & GRACE or not placed or _slot(note, event, 0) is None):
                    continue
                directions = (-1,) if kind == INVERTED_MORDENT else (1,)
                if kind in (TURN, INVERTED_TURN):
                    directions = (1, -1)
                deltas = {}
                for direction in directions:
                    explicit = (flags >> (9 if direction == 1 else 11)) & 3
                    accidental = explicit - 2 if explicit else None
                    if not explicit and placed:
                        if lanes is None:
                            lanes = _alterations(page, events, notes, owners)
                        lane = lanes.get(_slot(note, event, direction), ())
                        i = bisect_left(lane, (position,))
                        if i:
                            at, accidental = lane[i - 1]
                            if lane[bisect_left(lane, (at,))][1] != accidental:
                                break  # Conflicting simultaneous signs have no unique owner.
                    neighbor = _neighbor_midi(event, note, fifths, direction, accidental)
                    if neighbor is None:
                        break
                    deltas[direction] = neighbor - event['midi']
                else:
                    if kind == TRILL:
                        events[index] = dict(event, _trillUpperMidi=event['midi'] + deltas[1])
                    else:
                        # Relative intervals survive a subsequent part-wide sounding shift.
                        figure = (kind, bool(flags & QUALIFIER), deltas.get(1), deltas.get(-1))
                        events[index] = dict(event, _writtenFigure=figure)
                    changed = True
        pages.append(dict(page, events=events) if changed else page)
    return dict(document, pages=pages)


def windows(start, end, pitch, upper, timing):
    """Use the desktop pulse rate and keep the source attack and release exact."""
    if end - start < 3:
        yield start, end, pitch
        return
    seconds_at, tick_at, _ = timing
    seconds = seconds_at(start)
    duration = seconds_at(end) - seconds
    count = min(4095, max(3, math.floor(duration / .075 + .5)), end - start)
    if count % 2 == 0:
        count -= 1
    left = start
    for index in range(count):
        right = end if index + 1 == count else min(
            end - (count - index - 1), max(left + 1, round(tick_at(seconds + duration * (index + 1) / count))))
        yield left, right, upper if index % 2 else pitch
        left = right


def figure_windows(start, end, pitch, figure, timing):
    """Share the native ornament rates, leaving the last principal to the written release."""
    kind, qualified, upper, lower = figure
    turn = kind in (TURN, INVERTED_TURN)
    delayed = turn and qualified
    if turn:
        first, second = (upper, lower) if kind == TURN else (lower, upper)
        pattern = (first, 0, second, 0)
    elif kind == INVERTED_MORDENT:
        pattern = (0, lower, 0)
    else:
        pattern = (0, upper, 0, upper, 0) if qualified else (0, upper, 0)
    if end - start < len(pattern) + delayed or any(not 0 <= pitch + delta <= 127 for delta in pattern):
        yield start, end, pitch
        return
    seconds_at, tick_at, _ = timing
    onset = seconds_at(start)
    duration = seconds_at(end) - onset
    available = duration / 2 if delayed else duration
    step = min(.070 if turn else .055, available / (len(pattern) + 1))
    if delayed:
        onset += available
        right = max(start + 1, min(end - len(pattern), round(tick_at(onset))))
        yield start, right, pitch
        start = right
    for index, delta in enumerate(pattern, 1):
        remaining = len(pattern) - index
        right = end if not remaining else max(start + 1, min(end - remaining, round(tick_at(onset + index * step))))
        yield start, right, pitch + delta
        start = right
