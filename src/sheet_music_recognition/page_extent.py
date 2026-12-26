# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Conservative terminal extent for decoded page transitions."""
import math

from .musicxml_notation import DIVISIONS, ticks


def owns_terminal_span(note, source_notes, last_measure, last_start, start, end):
    """Use the same written tick bounds for notation and preview."""
    owner = note.get('sourceNoteIndex')
    return (last_measure >= 0 and note.get('measureIndex') == last_measure
            and type(owner) is int and 0 <= owner < len(source_notes)
            and source_notes[owner].get('measureIndex') == last_measure
            and last_start <= start < end <= last_start + 128 * DIVISIONS)


def _terminal_page(page):
    beats = page.get('measureBeats')
    notes = page.get('score', {}).get('notes')
    total = page.get('totalBeats')
    if not beats or not notes or total is None or not math.isclose(sum(beats), total, abs_tol=1e-6):
        return page
    extent = total
    nominal = None
    for event in page['events']:
        onset, duration = event['startBeat'], event['durationBeats']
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
    adjusted = [_terminal_page(page) for page in pages]
    if all(a is b for a, b in zip(adjusted, pages)):
        return document
    return dict(document, pages=adjusted)
