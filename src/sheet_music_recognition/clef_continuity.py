# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Resolve an unmarked ensemble lane from matching source clefs on adjacent pages."""
from collections import defaultdict

from .clef_export import LAYOUT
from .navigation import _bound_source_adjacent
from .typed_events import event_kind

_NATURAL = (0, 2, 4, 5, 7, 9, 11)


def _roster(score):
    notes = score.get('notes', ())
    if not notes or len(score.get('measures', ())) < 2:
        return None
    counts = {n.get('staffCount') for n in notes}
    if len(counts) != 1:
        return None
    count, = counts
    if type(count) is not int or not 3 <= count <= 16:
        return None
    lanes = defaultdict(list)
    for index, note in enumerate(notes):
        staff = note.get('staffIndex')
        if type(staff) is not int or not 0 <= staff < count or event_kind(note) != 'PITCHED':
            return None
        lanes[staff].append(index)
    if len(lanes) != count or any(len({notes[i]['measureIndex'] for i in lane}) < 2 for lane in lanes.values()):
        return None
    return [lanes[index] for index in range(count)]


def _stable_clefs(score, lanes):
    clefs = []
    for lane in lanes:
        values = {score['notes'][i].get('clefBottomDiatonic', -1) for i in lane}
        if len(values) != 1:
            return None
        clef, = values
        if clef not in LAYOUT:
            return None
        clefs.append(clef)
    return clefs


def _plain(note):
    return (not note.get('boundaryTies') and not note.get('tiedFromPrevious')
            and not note.get('articulations') and not note.get('harmonicSemitones')
            and not note.get('octaveShift') and note.get('openStringTouch') is None)


def _pitch(note, clef, key):
    octave, letter = divmod(clef + note['staffStep'], 7)
    accidental = note.get('writtenAccidental', 2)
    if accidental == 2:
        order = (3, 0, 4, 1, 5, 2, 6) if key >= 0 else (6, 2, 5, 1, 4, 0, 3)
        accidental = (1 if key > 0 else -1) if letter in order[:abs(key)] else 0
    return (octave + 1) * 12 + _NATURAL[letter] + (2 if accidental == 3 else accidental)


def _events_for_lane(score, events, lane, clef, measure_keys):
    edits = []
    for index in lane:
        event, note = events[index], score['notes'][index]
        if (event.get('clefInferred') is not True or event.get('sourceNoteIndex') != index
                or event_kind(event) != 'PITCHED' or not _plain(note)
                or event.get('writtenMidi') is not None or event.get('boundaryPitch') is not None
                or event.get('boundaryTies') or event.get('tiedFromPrevious')
                or any(event.get(field) != note[field] for field in ('staffIndex', 'staffCount', 'measureIndex'))):
            return []
        key = measure_keys[note['measureIndex']]
        old = _pitch(note, 30 if note['staffIndex'] == 0 else 18, key)
        new = _pitch(note, clef, key)
        if old != event.get('midi') or not 0 <= new <= 127:
            return []
        edits.append((index, dict(note, clefBottomDiatonic=clef), dict(event, midi=new, clefInferred=False)))
    return edits


def _consecutive(left, right):
    a, b = left.get('firstMeasureNumber', 0), right.get('firstMeasureNumber', 0)
    return b != 1 and not right.get('openingPickup') and (a <= 0 or b <= 0 or a + len(left.get('measures', ())) == b)


def resolve(pages, initial_key):
    """Use original neighboring pages as witnesses. A repaired page cannot seed a later repair."""
    if len(pages) < 3:
        return pages
    output = list(pages)
    key = initial_key
    for i, page in enumerate(pages):
        score = page.get('score', {})
        opening_key = key
        changes = sorted(score.get('keyChanges', ()), key=lambda mark: mark['measureIndex'])
        if changes:
            key = changes[-1]['fifths']
        if i == 0 or i == len(pages) - 1:
            continue
        previous, following = pages[i-1], pages[i+1]
        before, after = previous.get('score', {}), following.get('score', {})
        if (not _bound_source_adjacent(previous, page) or not _bound_source_adjacent(page, following)
                or not _consecutive(before, score) or not _consecutive(score, after)):
            continue
        left, middle, right = _roster(before), _roster(score), _roster(after)
        if left is None or middle is None or right is None or len(left) != len(middle) or len(right) != len(middle):
            continue
        left_clefs, right_clefs = _stable_clefs(before, left), _stable_clefs(after, right)
        if left_clefs is None or left_clefs != right_clefs:
            continue
        notes, events = list(score['notes']), list(page['events'])
        observed = [{notes[i]['clefBottomDiatonic'] for i in lane if notes[i].get('clefBottomDiatonic', -1) != -1}
                    for lane in middle]
        if len(notes) != len(events) or any(values and values != {clef} for values, clef in zip(observed, left_clefs)):
            continue
        measure_keys = [opening_key] * len(score['measures'])
        for mark in changes:
            start = mark['measureIndex']
            measure_keys[start:] = [mark['fifths']] * (len(measure_keys) - start)
        changed = False
        for lane, values, clef in zip(middle, observed, left_clefs):
            if values:
                continue
            for index, note, event in _events_for_lane(score, events, lane, clef, measure_keys):
                notes[index], events[index] = note, event
                changed = True
        if changed:
            output[i] = dict(page, events=events, score=dict(score, notes=notes))
    return output
