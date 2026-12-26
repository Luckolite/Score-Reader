# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Resolve an unmarked ensemble lane from matching source clefs on adjacent pages."""
from collections import defaultdict

from .clef_export import LAYOUT
from .navigation import _bound_source_adjacent
from .typed_events import event_kind
from .signature_context import openings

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
            and note.get('openStringTouch') is None)


def _pitch(note, clef, key):
    octave, letter = divmod(clef + note['staffStep'] + 7 * note.get('octaveShift', 0), 7)
    accidental = note.get('writtenAccidental', 2)
    if accidental == 2:
        order = (3, 0, 4, 1, 5, 2, 6) if key >= 0 else (6, 2, 5, 1, 4, 0, 3)
        accidental = (1 if key > 0 else -1) if letter in order[:abs(key)] else 0
    return (octave + 1) * 12 + _NATURAL[letter] + (2 if accidental == 3 else accidental)


def _events_for_lane(score, events, lane, clef, measure_keys):
    edits = []
    releases = {(n['measureIndex'] - delta, n['staffStep'])
                for n in (score['notes'][i] for i in lane) if n.get('tiedFromPrevious')
                for delta in (0, 1)}
    for index in lane:
        event, note = events[index], score['notes'][index]
        retained = note.get('clefBottomDiatonic', -1)
        if (event.get('clefInferred', False) is not (retained == -1)
                or event.get('clefBottomDiatonic', retained) != retained
                or event.get('sourceNoteIndex') != index
                or event_kind(event) != 'PITCHED' or event.get('writtenMidi') is not None
                or type(note.get('octaveShift', 0)) is not int or abs(note.get('octaveShift', 0)) > 2
                or event.get('octaveShift', 0) != note.get('octaveShift', 0)
                or event.get('tiedFromPrevious', False) != note.get('tiedFromPrevious', False)
                or any(event.get(field) != note[field] for field in ('staffIndex', 'staffCount', 'measureIndex'))):
            return []
        key = measure_keys[note['measureIndex']]
        new = _pitch(note, clef, key)
        if retained != -1:
            if new != event.get('midi'):
                return []
            continue
        if (not _plain(note) or event.get('boundaryPitch') is not None or event.get('boundaryTies')
                or (note['measureIndex'], note['staffStep']) in releases):
            return []
        old = _pitch(note, 30 if note['staffIndex'] == 0 else 18, key)
        if old != event.get('midi') or not 0 <= new <= 127:
            return []
        repaired = dict(event, midi=new, clefInferred=False)
        if 'clefBottomDiatonic' in event:
            repaired['clefBottomDiatonic'] = clef
        edits.append((index, dict(note, clefBottomDiatonic=clef), repaired))
    return edits


def _consecutive(previous, following):
    left, right = previous.get('score', {}), following.get('score', {})
    a, b = left.get('firstMeasureNumber', 0), right.get('firstMeasureNumber', 0)
    pickup = left.get('openingPickup', False)
    if (type(a) is not int or type(b) is not int or min(a, b) < 0 or b == 1
            or type(pickup) is not bool or pickup and a > 1 or right.get('openingPickup')):
        return False
    if b == 0 or a == 0 and not pickup:
        return True
    # Use written ordinals, exactly as in the score export. A proved pickup
    # is numbered zero and two continued system fragments make one bar.
    bars = left.get('measures', ())
    joins = previous.get('printedMeasureContinuations', [])
    if not isinstance(joins, list):
        return False
    last = -1
    for i in joins:
        if type(i) is not int or not last + 1 < i < len(bars):
            return False
        low, high = bars[i - 1].get('bottom'), bars[i].get('top')
        if (type(low) not in (int, float) or type(high) not in (int, float)
                or not 0 <= low < high <= 1
                or bars[i - 1].get('cadenceQuarterBeats') or bars[i].get('cadenceQuarterBeats')):
            return False
        last = i
    return (0 if pickup else a) + len(bars) - len(joins) == b


def resolve(pages, initial_key):
    """Use original neighboring pages as witnesses. A repaired page cannot seed a later repair."""
    if len(pages) < 3:
        return pages
    output = list(pages)
    for i, (page, opening_key, _) in enumerate(openings(pages, initial_key)):
        score = page.get('score', {})
        changes = sorted(score.get('keyChanges', ()), key=lambda mark: mark['measureIndex'])
        if i == 0 or i == len(pages) - 1:
            continue
        previous, following = pages[i-1], pages[i+1]
        before, after = previous.get('score', {}), following.get('score', {})
        if (not _bound_source_adjacent(previous, page) or not _bound_source_adjacent(page, following)
                or not _consecutive(previous, page) or not _consecutive(page, following)):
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
        for staff, (lane, clef) in enumerate(zip(middle, left_clefs)):
            missing = [i for i in lane if notes[i].get('clefBottomDiatonic', -1) == -1]
            if not missing:
                continue
            if any(notes[i].get('octaveShift') for i in missing):
                shifts = {context['notes'][i].get('octaveShift', 0)
                          for context, group in ((before, left[staff]), (score, lane), (after, right[staff]))
                          for i in group}
                if len(shifts) != 1:
                    continue
            for index, note, event in _events_for_lane(score, events, lane, clef, measure_keys):
                notes[index], events[index] = note, event
                changed = True
        if changed:
            output[i] = dict(page, events=events, score=dict(score, notes=notes))
    return output
