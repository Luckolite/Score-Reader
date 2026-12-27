# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Sound paired guitar tablature under a proved arrangement-local capo."""
from .navigation import source_pages_adjacent
from .signature_context import outgoing
from .typed_events import unique_event_indexes

_HEADER = 'printed-tab-capo:v1'
_ROW = 'printed-tab-capo-row:v1'
_NATURAL = (0, 2, 4, 5, 7, 9, 11)


def _read(event, source):
    if (event.get('kind') != 'UNRESOLVED_DIRECTION' or event.get('scope') != 'UNRESOLVED'
            or not event.get('eventId', '').startswith(source+':')
            or (event.get('staffIndex'), event.get('staffCount')) != (0, 1)):
        return None
    evidence = event.get('evidence', [])
    start, end, payload = (event.get(x) for x in ('start', 'end', 'targetEventId'))
    if (len(evidence) != 1 or evidence[0].get('sourceId') != source
            or evidence[0].get('staffIndex', 0) != 0 or evidence[0].get('staffCount', 1) != 1
            or start is None or end is None or start.get('quarterBeatOffset') != 0
            or end.get('quarterBeatOffset') != 0 or not isinstance(payload, str)):
        return None
    physical, left, right = evidence[0].get('pageIndex'), start.get('measureIndex'), end.get('measureIndex')
    if (type(physical) is not int or physical < 0 or type(left) is not int or type(right) is not int
            or not 0 <= left < right):
        return None
    return physical, left, right, payload


def _shift(capo, profile):
    counts = {}
    try:
        for item in profile.split(','):
            delta, count = map(int, item.split('='))
            if delta in counts or not -24 <= delta <= 0 or count <= 0:
                return 0
            counts[delta] = count
    except ValueError:
        return 0
    ranked = sorted(((counts.get(-delta, 0), delta) for delta in {0, 12, capo, capo+12}), reverse=True)
    highest, delta = ranked[0]
    return capo-delta if highest >= 3 and highest-ranked[1][0] >= 2 else 0


def _written_midi(note, keys, fifths):
    clef = note['clefBottomDiatonic']
    octave, letter = divmod((30 if clef == -1 else clef)+note['staffStep'], 7)
    accidental = note['writtenAccidental']
    if accidental == 2:
        for key in keys:
            if key['measureIndex'] <= note['measureIndex']:
                fifths = key['fifths']
        order = (3, 0, 4, 1, 5, 2, 6) if fifths >= 0 else (6, 2, 5, 1, 4, 0, 3)
        accidental = ((1 if fifths > 0 else -1) if letter in order[:abs(fifths)] else 0)
    return ((octave+1+note.get('octaveShift', 0))*12+_NATURAL[letter]
            + (2 if accidental == 3 else accidental) + note.get('harmonicSemitones', 0))


def _owns_header(page, physical, first):
    score = page['score']
    origin = (score.get('clockContextSource') or {}).get('origin') or {}
    index, count = origin.get('physicalPageIndex', -1), origin.get('physicalPageCount', 0)
    printed = score.get('firstMeasureNumber', 0)
    if (type(index) is not int or index not in (-1, physical)
            or type(count) is not int or count < 0 or count and physical >= count
            or type(printed) is not int or printed < 0 or first and printed and first != printed):
        return False
    # Legacy unbound page ordinals have no established base. Bound PDF ordinals are one-based.
    number = page.get('sourcePage', physical+1)
    return index < 0 or type(number) is int and number == physical+1


def _next_number(page, first, bars):
    """Only the written clock advances a printed header. Keep row coordinates physical."""
    spans = page.get('printedMeasureContinuations', [])
    if (not isinstance(spans, list) or any(type(i) is not int or not 0 < i < bars for i in spans)
            or len(set(spans)) != len(spans)):
        return None
    score = page['score']
    if spans:
        regions = score.get('measures', ())
        if len(regions) != bars:
            return None
        for i in spans:
            if not isinstance(regions[i-1], dict) or not isinstance(regions[i], dict):
                return None
            before, after = regions[i-1].get('bottom'), regions[i].get('top')
            if (type(before) not in (int, float) or type(after) not in (int, float)
                    or not 0 <= before < after <= 1):
                return None
    bars -= len(spans)
    if score.get('openingPickup'):
        # A printed bar one starts a new arrangement, including after a pickup-only page.
        return bars if first <= 1 and bars > 1 else None
    return first + bars if first else 0


def apply_capo(document):
    pages, previous, context, capo, changed = [], None, None, -1, False
    initial = key = document.get('initialKeyFifths', 0)
    for page in document['pages']:
        score = page.get('score', {})
        marks = score.get('expressiveEvents', [])
        headers = [parsed for event in marks if (parsed := _read(event, _HEADER)) is not None]
        if len(headers) != 1:
            previous, context, capo = page, None, -1
            pages.append(page)
            continue
        physical, start, end, header = headers[0]
        try:
            first, declared = map(int, header.split(':'))
        except ValueError:
            first, declared = -1, -3
        if (not _owns_header(page, physical, first) or start != 0
                or end != len(page['measureBeats']) or first < 0 or not -2 <= declared <= 12):
            previous, context, capo = page, None, -1
            pages.append(page)
            continue
        if (score.get('openingPickup') or context != (physical-1, first)
                or not source_pages_adjacent(previous, page)):
            capo, key = -1, initial
        current = page.get('initialKeyFifths', key)
        # The following page uses this context only if the header proves continuation.
        key, _ = outgoing(score, end, True, current, None)
        if declared != -2:
            capo = declared
        previous, context = page, (physical, _next_number(page, first, end))
        if capo <= 0:
            pages.append(page)
            continue
        rows = [parsed for event in marks if (parsed := _read(event, _ROW)) is not None]
        shifts = {}
        for i, (owner, left, right, profile) in enumerate(rows):
            if (owner != physical or not 0 <= left < right <= end or any(
                    j != i and a < right and b > left for j, (_, a, b, _) in enumerate(rows))):
                continue
            shift = _shift(capo, profile)
            if shift:
                shifts.update((bar, shift) for bar in range(left, right))
        events = list(page['events'])
        notes = score.get('notes', [])
        indexes = unique_event_indexes(events)
        keys = sorted(score.get('keyChanges', ()), key=lambda k: k['measureIndex'])
        for i, event in enumerate(events):
            owner = event.get('sourceNoteIndex')
            if (type(owner) is not int or not 0 <= owner < len(notes) or indexes.get(owner) != i
                    or event.get('kind', 'PITCHED') != 'PITCHED'):
                continue
            note = notes[owner]
            shift = shifts.get(note['measureIndex'], 0)
            if (not shift or note.get('kind', 'PITCHED') != 'PITCHED'
                    or (note['staffIndex'], note['staffCount']) != (0, 1)
                    or any(field in event and event[field] != note.get(field)
                           for field in ('staffIndex', 'staffCount', 'measureIndex', 'clefBottomDiatonic',
                                         'octaveShift'))):
                continue
            midi = _written_midi(note, keys, current)+shift
            if 0 <= midi <= 127:
                events[i] = dict(event, midi=midi, _printedCapoSounding=True, _printedCapoShift=shift)
                changed = True
        pages.append(dict(page, events=events))
    return dict(document, pages=pages) if changed else document
