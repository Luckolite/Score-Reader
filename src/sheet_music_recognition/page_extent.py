# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Conservative terminal extent for decoded page transitions."""
import math

from .musicxml_notation import DIVISIONS, ticks
from .typed_events import same_full_pitched_note, unique_event_indexes


def owns_terminal_span(note, source_notes, last_measure, last_start, start, end):
    """Use the same written tick bounds for notation and preview."""
    owner = note.get('sourceNoteIndex')
    return (last_measure >= 0 and note.get('measureIndex') == last_measure
            and type(owner) is int and 0 <= owner < len(source_notes)
            and source_notes[owner].get('measureIndex') == last_measure
            and last_start <= start < end <= last_start + 128 * DIVISIONS)


def _disputed_tail(events, updated, following):
    # Clipping a unison to the seam can create a new tie owner or displace
    # a real one. A carried accidental can also change the incoming pitch.
    pitches = {(e['staffIndex'], e['midi']) for e, old in zip(updated, events) if e is not old}
    for e in events:
        if e.get('boundaryTies') and (e.get('staffIndex', 0), e.get('midi')) in pitches:
            return True
    return any((e.get('tiedFromPrevious') or e.get('boundaryTies'))
               and abs(e['startBeat']) <= .125
               and (e.get('staffIndex', 0), e.get('midi')) in pitches
               for e in following['events'])


def _bounded_estimates(page, following):
    """An unknown value cannot move a barline or sustain into the next page."""
    total = page.get('totalBeats')
    events = page['events']
    if total is None or not any(e.get('durationFallback') is True for e in events):
        return page
    beats = page.get('measureBeats')
    notes = page.get('score', {}).get('notes')
    if not beats or not notes or not math.isclose(sum(beats), total, abs_tol=1e-6):
        return page
    updated = None
    indexes = None
    for i, event in enumerate(events):
        onset, duration = event['startBeat'], event['durationBeats']
        if onset + duration <= total + 2 / DIVISIONS:
            continue
        # A longer written release may establish a different page end. Keep
        # mixed or disputed evidence under the existing extent policy.
        if (event.get('durationFallback') is not True or not 0 < duration <= 128
                or not total - beats[-1] <= onset < total or ticks(total - onset) < 1
                or type(event.get('measureIndex')) is not int
                or event.get('writtenPlacement') is not None or event.get('grace')
                or event.get('tiedFromPrevious') or event.get('boundaryTies')):
            return page
        owner = event.get('sourceNoteIndex')
        if type(owner) is not int or not 0 <= owner < len(notes):
            return page
        if indexes is None:
            indexes = unique_event_indexes(events)
        note = notes[owner]
        if (indexes.get(owner) != i or not same_full_pitched_note(note, event)
                or note['measureIndex'] != len(beats) - 1
                or any(type(note[k]) is not int for k in ('staffIndex', 'staffCount', 'measureIndex'))
                or note.get('tiedFromPrevious') or note.get('boundaryTies')
                or note.get('articulations', 0) & (1 << 15) or note.get('followingRestBeats')
                or note.get('beamCount') or note.get('augmentationDots')
                or note.get('unbeamedDurationBeats')):
            return page
        if updated is None:
            updated = list(events)
        updated[i] = dict(event, durationBeats=total - onset)
    if updated is None:
        return page
    if following is not None:
        from .navigation import source_pages_adjacent
        if source_pages_adjacent(page, following) and _disputed_tail(events, updated, following):
            return page
    return dict(page, events=updated)


def bound_estimated_releases(document):
    pages = document['pages']
    bounded = [_bounded_estimates(page, pages[i+1] if i+1 < len(pages) else None)
               for i, page in enumerate(pages)]
    if all(a is b for a, b in zip(pages, bounded)):
        return document
    return dict(document, pages=bounded)


def terminal_page(page):
    """Use only an owned, explicit final release to extend the page clock."""
    beats = page.get('measureBeats')
    notes = page.get('score', {}).get('notes')
    total = page.get('totalBeats')
    if not beats or not notes or total is None or not math.isclose(sum(beats), total, abs_tol=1e-6):
        return page
    extent = total
    nominal = None
    for event in page['events']:
        onset, duration = event.get('startBeat'), event.get('durationBeats')
        if type(onset) not in (int, float) or type(duration) not in (int, float):
            return page  # Raw page tie resolution can also see incomplete timing rows.
        end = onset + duration
        if end <= total + 1e-6:
            continue
        # An estimated duration or a grace performance budget cannot establish a new barline.
        if (event.get('durationFallback') or event.get('grace')
                or event.get('kind', 'PITCHED') != 'PITCHED'
                or not math.isfinite(end) or onset < 0 or duration <= 0):
            return page
        if nominal is None:
            nominal = sum(ticks(v) for v in beats)
        start = ticks(onset)
        stop = start + ticks(duration)
        if stop <= nominal + 2:
            continue
        if not owns_terminal_span(event, notes, len(beats)-1, nominal-ticks(beats[-1]), start, stop):
            return page
        source = notes[event['sourceNoteIndex']]
        placement = event.get('writtenPlacement')
        if placement and (placement.get('principalIndex', -1) >= 0
                          or placement.get('onsetBeats') is None
                          or placement.get('durationBeats') is None
                          or ticks(placement['onsetBeats']) + nominal - ticks(beats[-1]) != start
                          or ticks(placement['durationBeats']) != stop - start):
            return page
        if (source.get('articulations', 0) & (1 << 15)
                or any(source.get(k, event.get(k)) != event.get(k) for k in ('staffIndex', 'staffCount'))):
            return page
        extent = max(extent, end)
    if extent == total:
        return page
    return dict(page, totalBeats=extent, measureBeats=[*beats[:-1], extent - sum(beats[:-1])])


def performed_extent(document):
    """Keep attacks and source data untouched when extending the last inferred measure."""
    pages = document['pages']
    adjusted = [terminal_page(page) for page in pages]
    if all(a is b for a, b in zip(adjusted, pages)):
        return document
    return dict(document, pages=adjusted)
