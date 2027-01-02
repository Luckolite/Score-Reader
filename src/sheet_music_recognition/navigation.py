# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Project decoded note events through the production Java route, without re-inference."""
import math
import struct
import warnings
from bisect import bisect_left, bisect_right
from ._java_export_bridge import pack_measure_beats, run_json_bridge
from ._written_bars import written_successor
from .semantic_wire import JUMPS, encode, integer, owned_start
from .tie_owners import tie_pitch
from .slide_performance import mark_linear_slide_visits
from .typed_events import event_kind, validate_unpitched, unique_event_indexes


def _bridge(data):
    return run_json_bridge(
        data, 'NavigationBridge', request_name='request.nav', output_name='route.json',
        temp_prefix='score-reader-navigation-', request_label='Navigation', engine_label='Navigation',
        missing_jar_error='Build the Java interpreter before exporting navigation',
    )


def _route(beats, directions):
    data = struct.pack('>ii', 0x4e415632, len(beats))
    data += pack_measure_beats(beats)
    return _bridge(data+encode(directions, [], len(beats)))


_REPEAT_WITNESS = ('unresolved-printed-repeat:', 'unresolved-printed-ending:')
_SECOND_ONLY = 'printed-second-pass-only:v1'
_OMIT_SECOND = 'printed-second-pass-omission:v1'
_BOTTOM_NOTE_SECOND_ONLY = 'printed-bottom-note-second-pass:v1'
_AUXILIARY_SECOND_ONLY = 'printed-auxiliary-second-pass:v1'
_AUXILIARY_OPENING = 'printed-auxiliary-opening:v1'


def _repeat_witnesses(page):
    return [event for event in page.get('score', {}).get('expressiveEvents', [])
            if event.get('kind') == 'UNRESOLVED_DIRECTION'
            and isinstance(event.get('eventId'), str)
            and event['eventId'].startswith(_REPEAT_WITNESS)]


def _requires_route(page):
    return bool(page.get('score', {}).get('playbackDirections') or _repeat_witnesses(page))


def _document_route(beats, directions, pages):
    data = bytearray(struct.pack('>ii', 0x4e415634, len(beats)))
    data += pack_measure_beats(beats)
    directions_wire = encode(directions, [], len(beats))
    data += directions_wire[:-4] + struct.pack('>i', len(pages))
    for i, page in enumerate(pages):
        count = len(page['measureBeats'])
        consecutive = i > 0 and source_pages_adjacent(pages[i-1], page)
        bound = consecutive and _bound_source_adjacent(pages[i-1], page)
        data += struct.pack('>ii??', count, page['score'].get('firstMeasureNumber', 0), consecutive, bound)
        data += encode([], _repeat_witnesses(page), count)[4:]
    return _bridge(data)


def _auxiliary_span(event, source, count):
    evidence = event.get('evidence', [])
    staff, staves = event.get('staffIndex', -1), event.get('staffCount', 0)
    first, last = event.get('start'), event.get('end')
    if (not event['eventId'].startswith(source + ':') or event['kind'] != 'UNRESOLVED_DIRECTION'
            or event['scope'] != 'VOICE' or not 0 <= staff < staves - 1
            or first is None or last is None or first['quarterBeatOffset'] != 0
            or last['quarterBeatOffset'] != 0 or not 0 <= first['measureIndex'] < last['measureIndex'] <= count
            or len(evidence) != 1 or evidence[0]['sourceId'] != source
            or evidence[0]['staffIndex'] != staff or evidence[0]['staffCount'] != staves):
        return False
    wording = ' '.join(evidence[0]['printedText'].lower().split())
    return wording == '' if source == _AUXILIARY_OPENING else wording in ('2nd time only', 'second time only')


def _auxiliary_staff_continuations(pages):
    result = None
    for index, (previous, following) in enumerate(zip(pages, pages[1:]), 1):
        prior, next_score = previous.get('score', {}), following.get('score', {})
        prior_count, next_count = len(previous['measureBeats']), len(following['measureBeats'])
        if (not written_successor(previous, following, require_numbers=True)
                or not _bound_source_adjacent(previous, following)):
            continue
        left = prior['clockContextSource']['origin']['physicalPageIndex']
        right = next_score['clockContextSource']['origin']['physicalPageIndex']
        outgoing = [e for e in prior.get('expressiveEvents', [])
                    if _auxiliary_span(e, _AUXILIARY_SECOND_ONLY, prior_count)
                    and e['end']['measureIndex'] == prior_count and e['evidence'][0]['pageIndex'] == left]
        incoming = [e for e in next_score.get('expressiveEvents', [])
                    if _auxiliary_span(e, _AUXILIARY_OPENING, next_count)
                    and e['start']['measureIndex'] == 0 and e['evidence'][0]['pageIndex'] == right]
        if len(outgoing) < 2 or len(incoming) != len(outgoing):
            continue
        outgoing.sort(key=lambda e: e['staffIndex'])
        incoming.sort(key=lambda e: e['staffIndex'])
        paired = list(zip(outgoing, incoming))
        if any(o['staffIndex'] != staff or i['staffIndex'] != staff
               or o['staffCount'] != len(paired) + 1 or i['staffCount'] != len(paired) + 1
               or o['start'] != outgoing[0]['start'] or i['end'] != incoming[0]['end']
               for staff, (o, i) in enumerate(paired)):
            continue
        carried = []
        for o, i in paired:
            if any(_auxiliary_span(e, _AUXILIARY_SECOND_ONLY, next_count)
                   and e['staffIndex'] == i['staffIndex'] and e['staffCount'] == i['staffCount']
                   and e['start']['measureIndex'] < i['end']['measureIndex']
                   for e in next_score.get('expressiveEvents', [])):
                continue
            word = dict(o['evidence'][0], pageIndex=right)
            mark = dict(i, eventId=f"{_AUXILIARY_SECOND_ONLY}:{right}:0:{i['staffIndex']}", evidence=[word])
            carried.append(mark)
        if not carried:
            continue
        score = dict(next_score, expressiveEvents=next_score.get('expressiveEvents', []) + carried)
        if result is None:
            result = list(pages)
        result[index] = dict(following, score=score)
    return pages if result is None else result


def _position_id(position):
    return str(struct.unpack('>i', struct.pack('>f', position))[0])


def _omitted_tail(page, mark, indexes, owned):
    """The detector requires a bracket from one beam start to a printed resumption."""
    proof = mark.get('evidence', [])
    start = mark.get('start') or {}
    bar = start.get('measureIndex')
    staff, count = mark.get('staffIndex'), mark.get('staffCount')
    physical = page.get('sourcePage')
    if (type(bar) is not int or not 0 <= bar < len(page['measureBeats'])
            or type(physical) is not int or physical < 1
            or _page_origin(page).get('physicalPageIndex', physical - 1) != physical - 1
            or type(staff) is not int or type(count) is not int or not 0 <= staff < count
            or mark['eventId'] != f'{_OMIT_SECOND}:{physical-1}:{bar}:{staff}'
            or mark.get('kind') != 'UNRESOLVED_DIRECTION' or mark.get('scope') != 'UNRESOLVED'
            or start.get('quarterBeatOffset') != 0
            or mark.get('end') != dict(measureIndex=bar + 1, quarterBeatOffset=0)
            or len(proof) != 1 or proof[0].get('sourceId') != _OMIT_SECOND
            or proof[0].get('pageIndex') != physical - 1
            or proof[0].get('staffIndex') != staff or proof[0].get('staffCount') != count):
        return set()
    words = ' '.join(str(proof[0].get('printedText', '')).casefold().replace('\u2019', "'").split())
    if words.rstrip('-\u2013\u2014').rstrip() not in ("don't play 2nd time", "don't play second time"):
        return set()
    lane = []
    attack = None
    for i, note in enumerate(page['score'].get('notes', [])):
        if (note.get('measureIndex'), note.get('staffIndex'), note.get('staffCount')) != (bar, staff, count):
            continue
        if not owned(i):
            return set()
        event = page['events'][indexes[i]]
        position = note.get('positionInMeasure')
        if type(position) not in (float, int) or not 0 <= position <= 1:
            return set()
        if _position_id(position) == mark.get('targetEventId'):
            if attack is not None or note.get('tiedFromPrevious') or event.get('tiedFromPrevious'):
                return set()
            attack = event['startBeat']
        lane.append((i, event['startBeat']))
    return {i for i, onset in lane if attack is not None and onset >= attack}


def _pass_owners(page):
    score = page.get('score', {})
    roster = score.get('notes', [])
    marks = score.get('expressiveEvents', [])
    if not any(isinstance(mark.get('eventId'), str) and mark['eventId'].startswith(
            (_AUXILIARY_SECOND_ONLY, _SECOND_ONLY, _BOTTOM_NOTE_SECOND_ONLY, _OMIT_SECOND))
               for mark in marks):
        return set(), set()
    indexes = unique_event_indexes(page['events'])
    boundaries = [0.]
    for duration in page['measureBeats']:
        boundaries.append(boundaries[-1] + duration)

    def owned(index):
        # Source indices survive some edits. Never silence a reassigned or
        # duplicated head, or a head that no longer starts in its marked bar.
        target = indexes.get(index)
        if target is None:
            return False
        raw, note = roster[index], page['events'][target]
        if (event_kind(raw) != event_kind(note)
                or any(type(note.get(field)) is not int or note[field] != raw.get(field)
                       for field in ('staffIndex', 'staffCount', 'measureIndex'))):
            return False
        bar, beat = note['measureIndex'], note.get('startBeat')
        return (0 <= bar < len(boundaries) - 1 and type(beat) in (int, float)
                and boundaries[bar] <= beat < boundaries[bar + 1])

    muted, omissions = set(), set()
    for mark in marks:
        if mark.get('eventId', '').startswith(_OMIT_SECOND + ':'):
            omissions.update(_omitted_tail(page, mark, indexes, owned))
            continue
        if _auxiliary_span(mark, _AUXILIARY_SECOND_ONLY, len(page['measureBeats'])):
            first, last = mark['start']['measureIndex'], mark['end']['measureIndex']
            muted.update(index for index, note in enumerate(roster)
                         if first <= note['measureIndex'] < last and note['staffIndex'] == mark['staffIndex']
                         and note['staffCount'] == mark['staffCount'] and owned(index))
            continue
        proof = mark.get('evidence', [])
        first, last = mark.get('start'), mark.get('end')
        bottom = mark.get('eventId', '').startswith(_BOTTOM_NOTE_SECOND_ONLY+':')
        source = _BOTTOM_NOTE_SECOND_ONLY if bottom else _SECOND_ONLY
        if (mark.get('kind') != 'UNRESOLVED_DIRECTION'
                or (bottom and mark.get('scope') != 'NOTE')
                or not mark.get('eventId', '').startswith(source+':')
                or len(proof) != 1 or proof[0].get('sourceId') != source
                or any(field in proof[0] and proof[0][field] != mark.get(field)
                       for field in ('staffIndex', 'staffCount'))
                or ('pageIndex' in proof[0] and (
                    not mark['eventId'].startswith(f"{source}:{proof[0]['pageIndex']}:")
                    or _page_origin(page).get('physicalPageIndex', -1) not in (-1, proof[0]['pageIndex'])))
                or first is None or first.get('quarterBeatOffset') != 0
                or last != dict(measureIndex=first['measureIndex']+1, quarterBeatOffset=0)):
            continue
        positions = set((mark.get('targetEventId') or '').split(','))
        if len(positions) < 2:
            continue
        candidates = {}
        for i, note in enumerate(roster):
            if (note['measureIndex'] != first['measureIndex']
                    or note['staffIndex'] != mark['staffIndex']
                    or note['staffCount'] != mark['staffCount']):
                continue
            position = _position_id(note['positionInMeasure'])
            if bottom:
                position += ':' + str(note['staffStep'])
            if position in positions:
                candidates[position] = i if position not in candidates else -1
        if len(candidates) != len(positions) or -1 in candidates.values():
            continue
        if all(owned(index) for index in candidates.values()):
            muted.update(candidates.values())
    return muted, omissions


def _second_only_owners(page):
    return _pass_owners(page)[0]


def _pass_exclusions(page, offset):
    second_only, omissions = _pass_owners(page)
    # Conflicting instructions cannot justify suppressing both visits.
    return {i: (offset + page['score']['notes'][i]['measureIndex'], 2 if i in omissions else 1)
            for i in omissions ^ second_only}


def _excluded_visits(occurrences):
    visits, partial = {}, set()
    for occurrence in occurrences:
        first, last = occurrence['start'], occurrence['end']
        measure = first['measureIndex']
        if first['quarterBeatOffset'] == 0 and last == dict(measureIndex=measure+1, quarterBeatOffset=0):
            visits.setdefault(measure, []).append(occurrence['occurrenceId'])
        else:
            partial.add(measure)
    excluded = {}
    for bar, ids in visits.items():
        if len(ids) == 2:
            excluded[bar, 1] = ids[0]
        if len(ids) >= 2 and bar not in partial:
            excluded[bar, 2] = ids[1]
    return excluded


def _page_origin(page):
    return (page.get('score', {}).get('clockContextSource') or {}).get('origin') or {}


def source_pages_adjacent(previous, following):
    """Legacy ordinals are usable only in the absence of contradictory provenance."""
    if 'sourcePage' in previous or 'sourcePage' in following:
        first, second = previous.get('sourcePage'), following.get('sourcePage')
        if type(first) is not int or type(second) is not int or first < 0 or second != first + 1:
            return False
    left, right = _page_origin(previous), _page_origin(following)
    if not left or not right:
        return True
    a, b = left.get('documentSha256'), right.get('documentSha256')
    if a and b and a != b:
        return False
    total, other = left.get('physicalPageCount', 0), right.get('physicalPageCount', 0)
    if total and other and total != other:
        return False
    i, j = left.get('physicalPageIndex', -1), right.get('physicalPageIndex', -1)
    return type(i) is int and type(j) is int and (i == -1 or j == -1 or 0 <= i == j - 1)


def _digest(value):
    return isinstance(value, str) and len(value) == 64 and all(ch in '0123456789abcdef' for ch in value)


def _bound_source_adjacent(previous, following):
    first, second = _page_origin(previous), _page_origin(following)
    page = first.get('physicalPageIndex')
    page_count = first.get('physicalPageCount')
    document = first.get('documentSha256')
    return (_digest(document) and document == second.get('documentSha256')
            and _digest(first.get('rasterSha256')) and _digest(second.get('rasterSha256'))
            and type(first.get('width')) is int and first['width'] > 0
            and type(second.get('width')) is int and second['width'] > 0
            and type(page_count) is int and page_count == second.get('physicalPageCount')
            and type(page) is int and 0 <= page < page_count - 1
            and page + 1 == previous.get('sourcePage')
            and page + 1 == second.get('physicalPageIndex')
            and page + 2 == following.get('sourcePage'))


def _verify_gap_owners(pages, gaps, occurrences):
    """A mark printed across an omitted page cannot be the sole owner of a jump."""
    missing = set(gaps)
    omitted, retained_ids = {}, set()
    count = 0
    for i, page in enumerate(pages):
        beats = page['measureBeats']
        opening = count in missing
        count += len(beats)
        closing = count in missing
        if not (opening or closing):
            continue
        for j, mark in enumerate(page.get('score', {}).get('playbackDirections', ())):
            kind = mark['kind']
            bar = mark['measureBoundary']
            beat = mark.get('details', {}).get('quarterBeatOffset', 0)
            if opening and not bar and not beat:
                end, position = False, count - len(beats)
            elif closing and (bar == len(beats) and not beat
                              or beats and bar == len(beats) - 1 and beat == beats[-1]):
                end, position = True, count
            else:
                continue
            if kind not in (0, 3, 1, 12, *JUMPS):
                continue
            # Java has already checked that equal source ids have equivalent
            # instructions. Do not re-run traversal for a witnessed duplicate.
            identity = position, kind, mark.get('details', {}).get('eventId', '')
            if not beats or end == (kind in (0, 3)):
                omitted[i, j] = identity
            else:
                retained_ids.add(identity)
    if retained_ids.issuperset(omitted.values()) or not any(
            mark['kind'] in JUMPS for page in pages
            for mark in page.get('score', {}).get('playbackDirections', ())):
        return
    # Let the same traversal resolve named destinations, pass selectors and
    # independently printed duplicates. Unused signs do not veto local music.
    beats, retained = [], []
    for i, page in enumerate(pages):
        retained.extend(row for j, row in enumerate(_page_directions(page, len(beats)))
                        if (i, j) not in omitted)
        beats.extend(page['measureBeats'])
    try:
        route = (_document_route(beats, retained, pages)['route']
                 if any(_repeat_witnesses(p) for p in pages) else _route(beats, retained))
    except ValueError as error:
        raise ValueError('Cannot verify navigation across omitted score pages') from error
    replay = route['occurrences']
    if (not route['complete'] or route['diagnostics'] or len(replay) != len(occurrences)
            or any(a[key] != b[key] for a, b in zip(replay, occurrences)
                   for key in ('start', 'end', 'phase', 'repeatPasses'))):
        raise ValueError('Navigation depends on a mark across omitted score pages')


def require_retained_navigation(pages, occurrences):
    gaps = []
    boundary = 0
    for previous, following in zip(pages, pages[1:]):
        boundary += len(previous['measureBeats'])
        if not source_pages_adjacent(previous, following):
            gaps.append(boundary)
    if not gaps:
        return
    if occurrences is None:
        raise ValueError('Navigation across a partial score requires source occurrences')
    for previous, following in zip(occurrences, occurrences[1:]):
        departure, destination = previous['end'], following['start']
        gap = bisect_right(gaps, destination['measureIndex'])
        if (gap < len(gaps)
                and (gaps[gap], 0) < (departure['measureIndex'], departure['quarterBeatOffset'])):
            raise ValueError('A navigation return crosses omitted score pages; include those pages to export playback')
    _verify_gap_owners(pages, gaps, occurrences)


def arrangement_ranges(pages):
    data = bytearray(struct.pack('>ii', 0x4e415032, len(pages)))
    for index, page in enumerate(pages):
        score = page.get('score', {})
        measures = score.get('measures', ())
        staves = max((note.get('staffCount', 0) for note in score.get('notes', ())), default=0)
        top = measures[0].get('top', 0) if measures else 0
        tempo = next((mark for mark in score.get('tempoChanges', ())
                      if mark['measureIndex'] == 0 and mark.get('positionInMeasure', 0) <= .5), {})
        meter = next((mark for mark in score.get('meterChanges', ())
                      if mark['measureIndex'] == 0), {})
        # Missing physical pages cannot prove either side of a new printed opening.
        if ((index > 0 and not source_pages_adjacent(pages[index-1], page))
                or (index+1 < len(pages) and not source_pages_adjacent(page, pages[index+1]))):
            staves = 0
        data += struct.pack('>iiifddii', len(page['measureBeats']),
                            score.get('firstMeasureNumber', 0), staves, top,
                            tempo.get('bpm', 0), tempo.get('beatUnit', 1),
                            meter.get('numerator', 0), meter.get('denominator', 0))
    return _bridge(data)


def _arrangement_starts(pages):
    starts = [page.get('score', {}).get('firstMeasureNumber', 0) for page in pages]
    for part in arrangement_ranges(pages)[1:]:
        index = part['firstPage']
        if starts[index] == 0:
            starts[index] = 1
    return starts


def tempo_restart_pages(pages):
    """Return starts that can need a reset from a previous arrangement's tempo."""
    if (not any(page.get('score', {}).get('firstMeasureNumber', 0) > 0 for page in pages[1:])
            or not any(page.get('score', {}).get('tempoChanges') for page in pages)):
        return set()
    return {part['firstPage'] for part in arrangement_ranges(pages)[1:]}


_REPEAT_CAPTION = 'unresolved-repeat-caption:'
_REPEAT_CAPTION_SOURCE = 'printed-repeat-caption:v1:'


def _caption_navigation(pages):
    def witnesses(page):
        return [event for event in page.get('score', {}).get('expressiveEvents', [])
                if event['kind'] == 'UNRESOLVED_DIRECTION'
                and event['eventId'].startswith(_REPEAT_CAPTION)]

    if len(pages) < 2 or not any(witnesses(page) for page in pages):
        return pages
    data = bytearray(struct.pack('>ii', 0x4e415234, len(pages)))
    starts = _arrangement_starts(pages)
    for index, page in enumerate(pages):
        score = page.get('score', {})
        durations = page['measureBeats']
        count = len(durations)
        consecutive = index > 0 and source_pages_adjacent(pages[index-1], page)
        data.extend(struct.pack('>ii?', count, starts[index], consecutive))
        bars = [[] for _ in durations]
        for note in score.get('notes', []):
            measure = note['measureIndex']
            clef = note.get('clefBottomDiatonic', -1)
            if 0 <= measure < count and clef != -1 and note.get('kind', 'PITCHED') == 'PITCHED':
                bars[measure].append(clef + note['staffStep'])
        for beats, pitches in zip(durations, bars):
            data.extend(struct.pack('>di', beats, len(pitches)))
            for pitch in pitches:
                data.extend(struct.pack('>i', pitch))
        data.extend(encode(score.get('playbackDirections', []),
                           _repeat_witnesses(page) + witnesses(page), count))
    recovered = _bridge(data)
    if not recovered:
        return pages
    result = list(pages)
    for index, directions in recovered.items():
        index = int(index)
        page = pages[index]
        score = page['score']
        resolved = {item['sourceId'][len(_REPEAT_CAPTION_SOURCE):]
                    for direction in directions for item in direction['details']['evidence']
                    if item['sourceId'].startswith(_REPEAT_CAPTION_SOURCE)}
        result[index] = dict(page, score=dict(
            score, playbackDirections=score.get('playbackDirections', []) + directions,
            expressiveEvents=[item for item in score.get('expressiveEvents', [])
                              if item['eventId'] not in resolved]))
    return result


def _same_document_segno(pages):
    def score(page):
        return page.get('score', {})

    kinds = [direction['kind'] for page in pages
             for direction in score(page).get('playbackDirections', [])]
    if len(pages) < 2 or kinds.count(2) < 2 or 0 not in kinds:
        return pages

    data = bytearray(struct.pack('>ii', 0x4e415235, len(pages)))
    starts = _arrangement_starts(pages)
    for index, page in enumerate(pages):
        source = score(page)
        origin = (source.get('clockContextSource') or {}).get('origin') or {}
        digest = origin.get('documentSha256')
        physical, count = origin.get('physicalPageIndex'), origin.get('physicalPageCount')
        width, height = origin.get('width'), origin.get('height')
        if not (_digest(digest) and _digest(origin.get('rasterSha256'))
                and type(physical) is int and physical == index
                and type(count) is int and physical < count <= 10000
                and page.get('sourcePage', physical + 1) == physical + 1
                and type(width) is int and width > 0 and type(height) is int and height > 0
                and width * height <= 20_000_000):
            digest, physical, count = '', -1, 0
        digest = digest.encode('ascii')
        durations = page['measureBeats']
        data.extend(struct.pack('>iiiiH', len(durations), starts[index], physical, count, len(digest)))
        data.extend(digest)
        bars = [{} for _ in durations]
        heads = source.get('notes', []) if digest else ()
        if any(type(n.get('positionInMeasure')) not in (float, int)
               or not 0 <= n['positionInMeasure'] <= 1 for n in heads):
            return pages
        for note in sorted(heads, key=lambda n: n['positionInMeasure']):
            measure = note['measureIndex']
            staff = note['staffIndex']
            clef = note.get('clefBottomDiatonic', -1)
            if (0 <= measure < len(bars) and 0 <= staff < 64 and clef != -1
                    and note.get('kind', 'PITCHED') == 'PITCHED'):
                bars[measure].setdefault(staff, []).append((
                    clef + note['staffStep'], note.get('beamCount', 0), note.get('augmentationDots', 0)))
        for beats, bar in zip(durations, bars):
            staves = max(bar, default=-1) + 1
            data.extend(struct.pack('>di', beats, staves))
            for staff in range(staves):
                attacks = bar.get(staff, ())
                data.extend(struct.pack('>i', len(attacks)))
                for attack in attacks:
                    data.extend(struct.pack('>iii', *attack))
        data.extend(encode(source.get('playbackDirections', []), [], len(durations)))

    recovered = _bridge(data)
    if not recovered:
        return pages
    result = list(pages)
    for index, mark in recovered.items():
        index = int(index)
        page = pages[index]
        result[index] = dict(page, score=dict(
            score(page), playbackDirections=score(page).get('playbackDirections', []) + [mark]))
    return result


def _navigation_pages(pages):
    # Common validated evidence for both clocks.
    return _auxiliary_staff_continuations(_same_document_segno(_caption_navigation(pages)))


def _page_directions(page, offset):
    # Check the local anchor before adding earlier pages. Otherwise an invalid
    # negative index or an overrun can silently become a different page's jump.
    count = len(page['measureBeats'])
    for direction in page.get('score', {}).get('playbackDirections', []):
        boundary = integer(direction['measureBoundary'], 0, count)
        details = direction.get('details', {})
        if not isinstance(details, dict):
            raise ValueError('Unknown navigation detail')
        owned_start(dict(measureIndex=boundary, quarterBeatOffset=details.get('quarterBeatOffset', 0)), count)
        row = dict(direction, measureBoundary=boundary + offset)
        end = details.get('end')
        if end is not None:
            row['details'] = dict(details, end=dict(end, measureIndex=end['measureIndex'] + offset))
        yield row


def written_repeat_spans(pages):
    """Return validated cross-page volta spans in physical document coordinates."""
    def has_ending(group):
        return any(event['eventId'].startswith('unresolved-printed-ending:')
                   for page in group for event in _repeat_witnesses(page))

    if len(pages) < 2 or not has_ending(pages):
        return
    pages = _navigation_pages(pages)
    offset = 0
    for part in arrangement_ranges(pages):
        group = pages[part['firstPage']:part['pageAfterLast']]
        if len(group) > 1 and has_ending(group):
            directions, beats = [], []
            try:
                for page in group:
                    directions.extend(_page_directions(page, len(beats)))
                    beats.extend(page['measureBeats'])
                recovered = _document_route(beats, directions, group)['recoveredDirections']
            except (ValueError, KeyError, TypeError):
                # An unqualified route cannot prove a written span. Retain local signs.
                recovered = []
            for mark in recovered:
                if mark['kind'] == 6:
                    mark['measureBoundary'] += offset
                    mark['details']['end']['measureIndex'] += offset
                    yield mark
        offset += sum(len(page['measureBeats']) for page in group)


def project_navigation(document, bpm=120):
    return _project_navigation(document, bpm, join_sustains=False)


def _project_navigation(document, bpm, *, join_sustains):
    pages = _navigation_pages(document['pages'])
    if pages is not document['pages']:
        document = dict(document, pages=pages)
    for page in pages:
        for note in page['events']:
            validate_unpitched(note)
    if not any(_requires_route(page) for page in pages):
        restarts = tempo_restart_pages(pages)
        if not restarts:
            return document
        return dict(document, pages=[dict(page, _resetInitialTempo=True) if i in restarts else page
                                     for i, page in enumerate(pages)])
    if len(pages)<=1:
        return _project_one(document, bpm, join_sustains=join_sustains)
    ranges=arrangement_ranges(pages)
    output,diagnostics,occurrences=[],[],[]
    for index, part in enumerate(ranges):
        first,last=part['firstPage'],part['pageAfterLast']
        played = _project_one(dict(document, pages=pages[first:last]), bpm, first,
                              reset_tempo=index > 0, join_sustains=join_sustains)
        output.extend(played['pages']);diagnostics.extend(played.get('navigationDiagnostics',[]))
        occurrences.extend(dict(occurrence,arrangementIndex=index,sourceFirstPage=first)
                           for occurrence in played.get('navigationOccurrences',[]))
    return dict(document,pages=output,navigationDiagnostics=diagnostics,navigationOccurrences=occurrences)


def _project_one(document, bpm=120, source_page_offset=0, *, reset_tempo=False, join_sustains=False):
    pages = document['pages']
    if not any(_requires_route(page) for page in pages):
        pages = mark_linear_slide_visits(pages, f'linear:{source_page_offset}')
        if reset_tempo and pages:
            pages[0] = dict(pages[0], _resetInitialTempo=True)
        return dict(document, pages=pages)
    from .source_tempo_clock import timed_changes
    beats, directions, notes, tempos = [], [], [], []
    offset = 0.0
    for page_index, page in enumerate(pages):
        local = list(page['measureBeats']); starts = [0.0]
        for value in local:
            if not isinstance(value, (int, float)) or not math.isfinite(value) or not .125 <= value <= 128:
                raise ValueError('Invalid decoded measure duration')
            starts.append(starts[-1]+value)
        if not math.isclose(starts[-1], page['totalBeats'], abs_tol=1e-6):
            raise ValueError('Decoded page extent disagrees with its measures')
        directions.extend(_page_directions(page, len(beats)))
        exclusions = _pass_exclusions(page, len(beats))
        for index, note in enumerate(page['events']):
            validate_unpitched(note)
            physical_page=page.get('sourcePage',page_index+source_page_offset)
            row = dict(note, startBeat=offset+note['startBeat'], sourceEventId=f'note:{physical_page}:{index}')
            if (not math.isfinite(row['startBeat']) or not math.isfinite(row['durationBeats'])
                    or row['durationBeats'] <= 0 or row['startBeat'] < offset
                    or row['startBeat'] >= offset+starts[-1]):
                raise ValueError('Invalid decoded note span')
            row.pop('_secondOnlyBar', None)
            row.pop('_excludedVisit', None)
            owner = note.get('sourceNoteIndex')
            if type(owner) is int and owner in exclusions:
                row['_excludedVisit'] = exclusions[owner]
            notes.append(row)
        for change, written in timed_changes(page):
            m = change['measureIndex']; position = change['positionInMeasure']
            if not 0 <= m < len(local) or not math.isfinite(position) or not 0 <= position <= 1:
                raise ValueError('Invalid decoded tempo anchor')
            if not math.isfinite(change['bpm']) or not 15 <= change['bpm'] <= 1600:
                raise ValueError('Invalid decoded tempo')
            tempos.append((offset+starts[m]+(local[m]*position if written is None else written),
                           change['bpm']))
        beats.extend(local); offset += starts[-1]
    starts = [0.0]
    for value in beats: starts.append(starts[-1]+value)
    # Traversal occurrences cover at most one source bar. Index overlapping note
    # spans once instead of scanning an entire document for every repeated bar.
    note_buckets=[[] for _ in beats]
    entries=0
    for note in notes:
        first=max(0,bisect_right(starts,note['startBeat'])-1)
        last=min(len(beats),bisect_left(starts,note['startBeat']+note['durationBeats']))
        entries+=max(0,last-first)
        if entries>1000000:
            raise ValueError('Decoded sustain spans exceed bounded export capacity')
        for measure in range(first,last):note_buckets[measure].append(note)
    if any(_repeat_witnesses(page) for page in pages):
        document_route = _document_route(beats, directions, pages)
        if not document_route['recoveredDirections'] and not directions:
            pages = mark_linear_slide_visits(pages, f'linear:{source_page_offset}')
            if reset_tempo and pages:
                pages[0] = dict(pages[0], _resetInitialTempo=True)
            return dict(document, pages=pages)
        route = document_route['route']
    else:
        route = _route(beats, directions)
    if not route['complete']:
        raise ValueError('Navigation traversal is incomplete: '+str(route['diagnostics']))
    if route['diagnostics']:
        raise ValueError('Navigation performance is unresolved: '+str(route['diagnostics']))
    require_retained_navigation(pages, route['occurrences'])
    tempos.sort(key=lambda item: item[0])
    tempo_positions = [at for at, _ in tempos]
    output_notes, output_tempos, spans = [], [], []
    prior_end = None
    from .staff_layout import sound_staff
    run_predecessors = {}
    unpitched_visits = {}
    sustains = {}
    run_visit = None
    slide_run_visit = None
    excluded = _excluded_visits(route['occurrences'])
    for occurrence in route['occurrences']:
        first, last = occurrence['start'], occurrence['end']
        source_start = starts[first['measureIndex']]+first['quarterBeatOffset']
        source_end = starts[last['measureIndex']]+last['quarterBeatOffset']
        performed = occurrence['performanceStartBeat']; span = source_end-source_start
        index = len(spans); spans.append(span)
        if prior_end is None or prior_end != source_start:
            slide_run_visit = occurrence['occurrenceId']
        contiguous = prior_end is not None and math.isclose(prior_end, source_start, abs_tol=1e-8)
        if not contiguous:
            run_predecessors.clear()
            unpitched_visits.clear()
            sustains.clear()
            run_visit = occurrence["occurrenceId"]
        for note in sorted(note_buckets[first['measureIndex']], key=lambda row: row['startBeat']):
            if occurrence['occurrenceId'] == excluded.get(note.get('_excludedVisit')):
                continue
            onset, finish = note['startBeat'], note['startBeat']+note['durationBeats']
            a, b = max(onset, source_start), min(finish, source_end)
            if b <= a: continue
            if event_kind(note) == 'UNPITCHED':
                owner = note['sourceEventId'] + '@' + str(run_visit)
                previous_end = unpitched_visits.get(owner)
                continuation = contiguous and previous_end is not None and math.isclose(previous_end, a, abs_tol=1e-8)
                output_notes.append(dict(note, measureIndex=index, startBeat=performed+a-source_start,
                    durationBeats=b-a, tiedFromPrevious=False, boundaryTies=0,
                    occurrenceId=occurrence['occurrenceId'], _unpitchedAttackId=owner,
                    _unpitchedContinuation=continuation, clippedEntry=onset < a))
                unpitched_visits[owner] = b
                continue
            # Resolve bar slices by exact source identity before comparing
            # pitches. Simultaneous unisons need independent release times.
            # Continuous slides have their own occurrence-aware resolver.
            join = join_sustains and not note.get('_slideOrigins')
            if join and onset < a:
                pending = sustains.pop(id(note), None)
                if pending and math.isclose(pending[0], a, abs_tol=1e-8):
                    head = pending[1]
                    head['durationBeats'] = performed + b - source_start - head['startBeat']
                    if b < finish:
                        sustains[id(note)] = b, head
                    continue
            lane = (*sound_staff(note), tie_pitch(note))
            tied = bool(note['tiedFromPrevious'])
            if onset < source_start: tied = contiguous and not join
            elif tied:
                # A jump can land just before a jittered tied onset. Its old
                # predecessor may have been skipped, even when a same-pitch
                # performed note happens to end nearby. Only source notes
                # already visited in this contiguous run can own that tie.
                lanes = [lane]
                if '_logicalStaff' not in note and note['staffIndex'] == 0 and note['staffCount'] in (1, 2):
                    lanes.append((3-note['staffCount'], 0, lane[2]))
                tied = any(run_predecessors.get(lane, float('inf')) < onset for lane in lanes)
            output_notes.append(dict(note, measureIndex=index, startBeat=performed+a-source_start,
                durationBeats=b-a, tiedFromPrevious=tied, boundaryTies=0,
                occurrenceId=occurrence['occurrenceId']))
            if join and b < finish:
                sustains[id(note)] = b, output_notes[-1]
            if onset < a and not tied:
                output_notes[-1].pop('_trillUpperMidi', None)
                output_notes[-1].pop('_writtenFigure', None)
                output_notes[-1].pop('_articulationGate', None)
                output_notes[-1].pop('_writtenEmphasis', None)
            if note.get('_slideOrigins'):
                output_notes[-1]['_slideContext'] = dict(
                    visitId=f'navigation:{source_page_offset}:{slide_run_visit}',
                    attack=onset == a and not note.get('tiedFromPrevious', False),
                    clippedEntry=onset < a, clippedRelease=b < finish)
            run_predecessors[lane] = min(onset, run_predecessors.get(lane, onset))
        # A jump restores the last visible source tempo, including the jump
        # point. A contiguous visit preserves all changes there in stable order.
        if not contiguous or not output_tempos:
            first_change = bisect_right(tempo_positions, source_start)
            current = tempos[first_change - 1][1] if first_change else bpm
            output_tempos.append(dict(measureIndex=index, positionInMeasure=0, bpm=current))
        else:
            first_change = bisect_left(tempo_positions, source_start)
        limit = bisect_left(tempo_positions, source_end, first_change)
        for change in range(first_change, limit):
            at, value = tempos[change]
            output_tempos.append(dict(measureIndex=index, positionInMeasure=(at-source_start)/span, bpm=value))
        prior_end = source_end
    total = route['occurrences'][-1]['performanceEndBeat'] if spans else 0
    return dict(document, navigationDiagnostics=route['diagnostics'], navigationOccurrences=route['occurrences'],
        pages=[dict(events=output_notes, measureBeats=spans, totalBeats=total,
                    score=dict(tempoChanges=output_tempos))])
