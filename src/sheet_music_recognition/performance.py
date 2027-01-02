# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Expressive previews through the shared Java policy, preserving the written document."""
import copy
import math
import struct
from bisect import bisect_left
from collections import defaultdict
from ._java_export_bridge import pack_measure_beats, run_json_bridge
from .navigation import (arrangement_ranges, require_retained_navigation, source_pages_adjacent, _navigation_pages,
                         _document_route, _excluded_visits, _repeat_witnesses,
                         _requires_route, _pass_exclusions, _page_directions)
from .printed_tempo_spans import preserve_end, resolve_pages, has_open
from .semantic_wire import TEMPO_MARKING_VERSION, encode
from .typed_events import event_kind, validate_unpitched
from .rest_kinds import rest_kind, full_measure_span
from .tremolo_wire import performance_pairs
from .tremolo_performance import source_spans, pulse_windows
from .tie_owners import releasing_links, sound_lanes, tie_pitch

_TEMPO_ONSET = {'RITARDANDO', 'RALLENTANDO', 'RITENUTO', 'ACCELERANDO',
                'A_TEMPO', 'TEMPO_PRIMO', 'TEMPO_MARKING', 'SAME_TEMPO', 'METRIC_MODULATION'}
SUPPORTED = _TEMPO_ONSET | {'FERMATA', 'BREATH', 'CAESURA', 'SFORZANDO',
                           'SFORZATO', 'SFORZANDO_PIANO', 'PEDAL_DOWN', 'PEDAL_UP'}


def _bridge(data, source_clock=False, *, piano=False):
    java = 'PerformanceBridge$WithSourceClock' if source_clock else 'PerformanceBridge'
    if piano:
        java = 'PerformanceBridge$WithPianoClock' if source_clock else 'PerformanceBridge$WithPiano'
    return run_json_bridge(
        data, java,
        request_name='request.expr', output_name='performance.json',
        temp_prefix='score-reader-expression-', request_label='Expressive performance',
        engine_label='Expressive',
    )


def _text(value):
    raw = value.encode('utf-8')
    if not raw or len(raw) > 4096:
        raise ValueError('Invalid expressive identity')
    return struct.pack('>i', len(raw))+raw


def _anchor(beat, starts):
    for index in range(len(starts)-1):
        if beat < starts[index+1]-1e-8:
            return dict(measureIndex=index, quarterBeatOffset=max(0, beat-starts[index]))
    if not math.isclose(beat, starts[-1], abs_tol=1e-7):
        raise ValueError('Expressive anchor outside page')
    return dict(measureIndex=len(starts)-1, quarterBeatOffset=0)


class _ColumnIndex:
    """Index a page lazily. No projected owner is retained beyond this export."""

    def __init__(self, page):
        self.raw = page.get('score', {}).get('notes', ())
        self.events = page['events']
        self.by_staff = None

    def at(self, bar, staff, count):
        if self.by_staff is None:
            self.by_staff = defaultdict(list)
            self.conflicts = set()
            for i, source in enumerate(self.raw):
                key = source.get('measureIndex'), source.get('staffIndex'), source.get('staffCount')
                self.by_staff[key].append(i)
            for i, event in enumerate(self.events):
                owner = event.get('sourceNoteIndex')
                if type(owner) is int and owner != i:
                    self.conflicts.add(owner)
        return self.by_staff.get((bar, staff, count), ())

    def owns(self, indices):
        # Reject stale slots as a whole. Older guides can omit explicit indices.
        for i in indices:
            source, event = self.raw[i], self.events[i]
            owner = event.get('sourceNoteIndex', i)
            if (type(owner) is not int or owner != i or i in self.conflicts
                    or any(field in event and (type(event[field]) is not int or event[field] != source[field])
                           for field in ('measureIndex', 'staffIndex', 'staffCount'))
                    or 'kind' in source and event_kind(event) != event_kind(source)):
                return False
        return True


def _column_members(expression, page, column_index=None, *, matches_position=None):
    from . import cue_caption
    if cue_caption.owns(expression):
        return cue_caption.members(expression, page)
    if expression.get('kind') == 'ARPEGGIO':
        from .arpeggio_notation import target_indices
        return target_indices(expression, page)
    target = expression.get('targetEventId') or ''
    sources = {'fermata-raw-ink'} if expression['kind'] == 'FERMATA' else {'printed-expression-word', 'printed-expression-symbol'}
    prefix = 'printed-attack:' if expression['kind'] == 'FERMATA' else 'expression-column:'
    if not target.startswith(prefix) or not any(e['sourceId'] in sources for e in expression['evidence']):
        return []
    try:
        m, staff, count, bits = map(int, target[len(prefix):].split(':'))
        position = struct.unpack('>f', struct.pack('>I', bits & 0xffffffff))[0]
    except (ValueError, struct.error):
        return []
    if not math.isfinite(position) or not 0 <= position <= 1:
        return []
    if (not 0 <= staff < count or staff != expression['staffIndex'] or count != expression['staffCount']
            or any(not -2147483648 <= value <= 2147483647 for value in (m, staff, count, bits))
            or m < 0 or any(e.get('staffIndex', staff) != staff or e.get('staffCount', count) != count
                            for e in expression['evidence'] if e.get('sourceId') in sources)):
        return []
    notes = page.get('score', {}).get('notes', [])
    # Main exports each decoded head in the same order. Refuse any missing correspondence.
    if len(notes) != len(page['events']):
        return []
    columns = column_index or _ColumnIndex(page)
    candidates = columns.at(m, staff, count)
    if matches_position is None:
        indices = [i for i in candidates if abs(notes[i]['positionInMeasure']-position) <= .018]
    else:
        indices = [i for i in candidates if matches_position(notes[i]['positionInMeasure'], position)]
    return indices if columns.owns(indices) else []


def _rest_owned(expression):
    return expression['kind'] == 'FERMATA' and (expression.get('targetEventId') or '').startswith('printed-rest:') \
        and any(e['sourceId'] == 'fermata-rest-raw-ink' for e in expression['evidence'])


def _rest_identity(expression, prefix='printed-rest:'):
    target = expression.get('targetEventId') or ''
    if not target.startswith(prefix):
        return None
    try:
        m, staff, count, bits = map(int, target[len(prefix):].split(':'))
        position = struct.unpack('>f', struct.pack('>I', bits & 0xffffffff))[0]
    except (ValueError, struct.error):
        return None
    if (not math.isfinite(position) or not 0 <= position <= 1 or not 0 <= staff < count or m < 0
            or any(not -2147483648 <= value <= 2147483647 for value in (m, staff, count, bits))
            or staff != expression['staffIndex'] or count != expression['staffCount']):
        return None
    return m, staff, count, position


def _rest_span(expression, page, column_index=None):
    """Owned full silent voice, or the same exact literal-slot proof as the Java detector."""
    identity = _rest_identity(expression) if _rest_owned(expression) else None
    if identity is None:
        return None
    m, staff, count, position = identity
    beats = page.get('measureBeats')
    if not isinstance(beats, (list, tuple)) or not 0 <= m < len(beats):
        # The typed full-rest resolver diagnoses missing performed spans below.
        if not any(rest_kind(r) == 'FULL_MEASURE' and r.get('measureIndex') == m
                   and r.get('staffIndex') == staff and r.get('staffCount') == count
                   for r in page.get('score', {}).get('rests', [])):
            return None
    return _rest_column_span(page, m, staff, count, position, .018, column_index)


def _rest_direction_span(expression, page, column_index=None):
    identity = _rest_identity(expression, 'expression-rest-column:')
    if identity is None or identity[0] >= len(page['measureBeats']):
        return None
    sources = {e.get('sourceId') for e in expression.get('evidence', ())
               if e.get('staffIndex', identity[1]) == identity[1]
               and e.get('staffCount', identity[2]) == identity[2]}
    if (not sources.intersection(('printed-expression-word', 'printed-expression-symbol'))
            or expression['kind'] in ('BREATH', 'CAESURA') and 'printed-expression-symbol' not in sources):
        return None
    return _rest_column_span(page, *identity, .018, column_index)


def _resolve_rest_direction(expression, page, column_index):
    """Mirror the source detector's distinct onset and release roles."""
    pause = expression['kind'] in ('BREATH', 'CAESURA')
    if expression.get('start') is not None or not (pause or expression['kind'] in _TEMPO_ONSET):
        return
    span = _rest_direction_span(expression, page, column_index)
    if span is None:
        return
    first, last = span
    if pause:
        bar = last['measureIndex']
        if math.isclose(last['quarterBeatOffset'], page['measureBeats'][bar], abs_tol=1e-8):
            last = dict(measureIndex=bar + 1, quarterBeatOffset=0)
        expression.update(start=last, end=None, scope='PART')
    else:
        expression.update(start=first, end=preserve_end(expression, first, page),
                          scope='UNRESOLVED' if has_open(expression) else 'SCORE')


def _rest_column_span(page, m, staff, count, position, tolerance, column_index=None,
                      *, printed_tail_prefix=False):
    belongs = lambda row: row['measureIndex'] == m and row['staffIndex'] == staff and row['staffCount'] == count
    rests = [r for r in page.get('score', {}).get('rests', []) if belongs(r)]
    for row in rests:
        if rest_kind(row) == 'FULL_MEASURE':
            full_measure_span(page, row)
    targets = [r for r in rests if abs(r['positionInMeasure']-position) <= tolerance]
    if len(targets) != 1:
        return None
    target = targets[0]
    if rest_kind(target) == 'FULL_MEASURE':
        beats = full_measure_span(page, target)
        return dict(measureIndex=m, quarterBeatOffset=0), dict(measureIndex=m, quarterBeatOffset=beats)
    raw = page.get('score', {}).get('notes', [])
    if len(raw) != len(page['events']):
        return None
    duration = target['durationBeats']; beats = page['measureBeats'][m]
    if not math.isfinite(duration) or not 0 < duration <= beats:
        return None
    column_index = column_index or _ColumnIndex(page)
    indices = column_index.at(m, staff, count)
    if not column_index.owns(indices):
        return None
    columns = [(raw[i], page['events'][i]) for i in indices]
    if any(abs(r['positionInMeasure']-position) <= tolerance or n.get('durationFallback', False) for r, n in columns):
        return None
    before = max((r['positionInMeasure'] for r, _ in columns if r['positionInMeasure'] < position), default=-1)
    after = min((r['positionInMeasure'] for r, _ in columns if r['positionInMeasure'] > position), default=2)
    bar_start = sum(page['measureBeats'][:m])
    start = max((n['startBeat']+n['durationBeats']-bar_start for r, n in columns if r['positionInMeasure'] == before), default=0)
    end = min((n['startBeat']-bar_start for r, n in columns if r['positionInMeasure'] == after), default=beats)
    slot = [r for r in rests if rest_kind(r) == 'LITERAL' and before < r['positionInMeasure'] < after]
    if any(not math.isfinite(r['durationBeats']) or r['durationBeats'] <= 0 for r in slot):
        return None
    length = sum(r['durationBeats'] for r in slot)
    if not math.isclose(end-start, length, abs_tol=1e-7):
        # A timed release can own a printed rest prefix of a longer padded tail.
        # Keep this opt-in for notation: pedal hooks still require an exact silence slot.
        previous = [r for r, n in columns if r['positionInMeasure'] == before
                    and math.isclose(n['startBeat'] + n['durationBeats'] - bar_start, start, abs_tol=1e-7)]
        if (not printed_tail_prefix or after != 2 or len(slot) != 1 or not 0 < length < end-start
                or not previous or not all(math.isclose(r.get('followingRestBeats', 0), length, abs_tol=1e-7)
                                           for r in previous)):
            return None
        end = start + length
    if any(n['startBeat']-bar_start < end-1e-7 and n['startBeat']+n['durationBeats']-bar_start > start+1e-7 for _, n in columns):
        return None
    # The target identity stores binary32 while the rest row uses a decimal position.
    target_position = target['positionInMeasure']
    onset = start + sum(r['durationBeats'] for r in slot if r['positionInMeasure'] < target_position)
    return dict(measureIndex=m, quarterBeatOffset=onset), dict(measureIndex=m, quarterBeatOffset=onset+duration)


def _pedal_span(expression, page, column_index=None):
    """Resolve persisted hook columns using the final exported musical clock, never page spacing."""
    target = expression.get('targetEventId') or ''
    single = target.startswith('pedal-glyph-column-v1:')
    if expression['kind'] not in ('PEDAL_DOWN', 'PEDAL_UP') or not (single or target.startswith('pedal-hooks-v1:')):
        return None
    try:
        prefix = 'pedal-glyph-column-v1:' if single else 'pedal-hooks-v1:'
        fields = list(map(int, target[len(prefix):].split(':')))
        if len(fields) != (6 if single else 10) or any(not -2147483648 <= value <= 2147483647 for value in fields):
            return None
        staff, count = fields[-2:]
        if staff < 0 or count <= staff or staff != expression['staffIndex'] or count != expression['staffCount']:
            return None
        if not any(e['sourceId'] == ('printed-pedal-glyph' if single else 'printed-pedal-bracket') and e['staffIndex'] == staff
                   and e['staffCount'] == count for e in expression.get('evidence', [])):
            return None
        anchors = []
        raw = page.get('score', {}).get('notes', [])
        starts = [0.]
        for duration in page['measureBeats']:
            starts.append(starts[-1]+duration)
        for m, kind, bits, tolerance_bits in ((fields[:4], fields[:4]) if single else (fields[:4], fields[4:8])):
            position, tolerance = (struct.unpack('>f', struct.pack('>I', v & 0xffffffff))[0]
                                   for v in (bits, tolerance_bits))
            if not 0 <= m <= len(page['measureBeats']) or kind not in (0, 1, 2) \
                    or not math.isfinite(position) or not 0 <= position <= 1 \
                    or not math.isfinite(tolerance) or not 0 <= tolerance <= .100000002:
                return None
            if kind == 0:
                anchors.append(dict(measureIndex=m, quarterBeatOffset=0))
                continue
            if m == len(page['measureBeats']) or len(raw) != len(page['events']):
                return None
            if kind == 2:
                span = _rest_column_span(page, m, staff, count, position, max(tolerance, .018), column_index)
                if span is None:
                    return None
                anchors.append(span[0])
                continue
            column_index = column_index or _ColumnIndex(page)
            indices = [i for i in column_index.at(m, staff, count)
                       if not raw[i].get('articulations', 0) & (1 << 15)
                       and abs(raw[i]['positionInMeasure']-position) <= tolerance]
            if not indices or not column_index.owns(indices):
                return None
            notes = [page['events'][i] for i in indices]
            if any(n.get('durationFallback', False) or not math.isfinite(n['startBeat'])
                   or not math.isclose(n['startBeat'], notes[0]['startBeat'], abs_tol=.001) for n in notes):
                return None
            beat = notes[0]['startBeat']
            if not starts[m] <= beat <= starts[m+1]:
                return None
            anchors.append(_anchor(beat, starts))
        if not single and (anchors[0]['measureIndex'], anchors[0]['quarterBeatOffset']) >= \
                (anchors[1]['measureIndex'], anchors[1]['quarterBeatOffset']):
            return None
        if single and expression['kind'] == 'PEDAL_DOWN' and anchors[0]['measureIndex'] == len(page['measureBeats']):
            return None
        return tuple(anchors)
    except (ValueError, struct.error, KeyError, TypeError):
        return None


def _resolve_pedal(expression, page, column_index=None):
    if expression['kind'] in ('PEDAL_DOWN', 'PEDAL_UP') \
            and (expression.get('targetEventId') or '').startswith('expression-column:') \
            and any(e['sourceId'] == 'printed-expression-word' for e in expression.get('evidence', [])):
        # Literal cues need final written-column proof in both playback and MusicXML.
        expression['start'], expression['end'], expression['scope'] = None, None, 'UNRESOLVED'
    # Revalidate cached columns even when old anchors claim to be resolved.
    if (expression.get('targetEventId') or '').startswith(('pedal-hooks-v1:', 'pedal-glyph-column-v1:')) \
            and expression['kind'] in ('PEDAL_DOWN', 'PEDAL_UP'):
        span = _pedal_span(expression, page, column_index)
        down = expression['kind'] == 'PEDAL_DOWN'
        expression['start'] = span[0 if down else 1] if span else None
        expression['end'] = span[1] if span and down and not (expression.get('targetEventId') or '').startswith('pedal-glyph-column-v1:') else None
        expression['scope'] = 'PART' if span else 'UNRESOLVED'
    elif any(e.get('sourceId') == 'printed-pedal-glyph' for e in expression.get('evidence', [])):
        expression['start'], expression['end'], expression['scope'] = None, None, 'UNRESOLVED'
    return expression


def _integrate_tempo(length, bpm, slope):
    if abs(slope) < 1e-12:
        return 60 * length / bpm
    return 60 / slope * math.log1p(slope * length / bpm)


class _PlaybackClock:
    """Index the Java bridge's ordered tempo segments and holds once per route."""

    def __init__(self, performance):
        self.segment_ends = []
        self.segments = []
        self.active_prefix = [0.]
        self.final_bpm = performance['openingBpm']
        for segment in performance['segments']:
            first, last = segment['startBeat'], segment['endBeat']
            start_bpm, self.final_bpm = segment['startBpm'], segment['endBpm']
            slope = (self.final_bpm - start_bpm) / (last - first)
            self.segment_ends.append(last)
            self.segments.append((first, start_bpm, slope))
            self.active_prefix.append(
                self.active_prefix[-1] + _integrate_tempo(last - first, start_bpm, slope))

        self.hold_beats = []
        self.hold_prefix = [0.]
        self.sustained_beats = defaultdict(list)
        for hold in performance['holds']:
            beat = hold['beat']
            self.hold_beats.append(beat)
            self.hold_prefix.append(self.hold_prefix[-1] + hold['seconds'])
            for target in hold['sustainedTargets']:
                self.sustained_beats[target].append(beat)

    def seconds(self, beat, after):
        segment = bisect_left(self.segment_ends, beat)
        active = self.active_prefix[segment]
        if segment < len(self.segments):
            first, bpm, slope = self.segments[segment]
            if beat > first:
                active += _integrate_tempo(beat - first, bpm, slope)
        else:
            end = self.segment_ends[-1] if self.segment_ends else 0.
            active += max(0, beat - end) * 60 / self.final_bpm

        hold = bisect_left(self.hold_beats, beat)
        if after:
            while hold < len(self.hold_beats) and math.isclose(
                    self.hold_beats[hold], beat, abs_tol=1e-8):
                hold += 1
        return active + self.hold_prefix[hold]


class _AttackIndex:
    """Find attacks near a beat while preserving the bridge's order on gain ties."""

    def __init__(self, attacks):
        by_staff = defaultdict(list)
        for order, attack in enumerate(attacks):
            staff = attack['staffIndex'], attack['staffCount']
            by_staff[staff].append((attack['beat'], order, attack))
        self.by_staff = {}
        for staff, rows in by_staff.items():
            rows.sort()
            self.by_staff[staff] = ([row[0] for row in rows], rows)

    def at(self, staff_index, staff_count, beat):
        staff = self.by_staff.get((staff_index, staff_count))
        if staff is None:
            return None
        beats, rows = staff
        first = bisect_left(beats, beat)
        while first and math.isclose(beats[first - 1], beat, abs_tol=1e-7):
            first -= 1

        best = best_key = None
        for index in range(first, len(rows)):
            candidate, order, attack = rows[index]
            if not math.isclose(candidate, beat, abs_tol=1e-7):
                break
            key = attack['gain'], -order
            if best_key is None or key > best_key:
                best, best_key = attack, key
        return best


def _close_pedal_section(expressions, begin):
    """Only later releases from this same source section can close a depression."""
    releases = {}
    for i in range(begin, len(expressions)):
        event = expressions[i]
        if event['kind'] == 'PEDAL_UP' and event['scope'] == 'PART' and event['start'] is not None:
            anchor = event['start']
            part = event['staffCount']
            releases[part] = max(releases.get(part, (-1, 0)),
                                 (anchor['measureIndex'], anchor['quarterBeatOffset']))
    for i in range(begin, len(expressions)):
        event = expressions[i]
        if event['kind'] == 'PEDAL_DOWN' and event['scope'] == 'PART' and event['start'] is not None:
            anchor = event['start']
            if releases.get(event['staffCount'], (-1, 0)) <= (anchor['measureIndex'], anchor['quarterBeatOffset']):
                event['scope'] = 'UNRESOLVED'


def _pedal_pair(pages, controls):
    """Route a mixed system only when the printed brace and opening roster agree."""
    if not controls or controls[0]['staffCount'] < 3:
        return None
    from .grand_staff_export import pairing_context
    from .printed_staff_labels import owns
    pages, pair = pairing_context(pages)
    if not pair:
        return None
    upper, lower, count = pair
    if any(c['staffCount'] != count or c['staffIndex'] not in (upper, lower) for c in controls):
        return None
    names = {}
    for index, page in enumerate(pages):
        for mark in page['score'].get('expressiveEvents', ()):
            if mark.get('kind') in ('PEDAL_DOWN', 'PEDAL_UP'):
                if mark.get('staffCount') != count or mark.get('staffIndex') not in (upper, lower):
                    return None
            if not owns(mark):
                continue
            staff = mark.get('staffIndex')
            ink = mark['evidence'][0]
            text = ink.get('printedText')
            anchor = mark.get('start')
            if (mark.get('staffCount') != count or type(staff) is not int or not 0 <= staff < count
                    or ink.get('staffIndex') != staff or ink.get('staffCount') != count
                    or mark.get('scope') != 'PART' or staff == lower
                    or not isinstance(anchor, dict) or not isinstance(text, str)):
                return None
            name = text.strip().lower()
            if index == 0 and anchor.get('measureIndex') == anchor.get('quarterBeatOffset') == 0:
                names.setdefault(staff, name)
            if names.get(staff) != name:
                return None
    if names.get(upper) != 'piano' or len(names) != count - 1:
        return None
    if any(name not in ('violin', 'viola', 'violoncello', 'cello', 'double bass', 'flute',
                         'piccolo', 'clarinet', 'oboe', 'bassoon', 'horn', 'trumpet', 'trombone', 'tuba')
           for staff, name in names.items() if staff != upper):
        return None
    return pair


def _perform_one(pages, bpm, slide_group=0, source_clocks=None, *, piano=False):
    from .staff_layout import sound_staff
    pages = resolve_pages(pages)
    beats, numeric, expressions, bindings, sounds, aliases, payloads, directions = [], [], [], {}, [], {}, [], []
    paired_sounds = {}
    tied_entries = {}
    revisit = any(_requires_route(page) for page in pages)
    source_rows, source_keys, page_pairs, source_offset = [], [], [], 0.
    for page_index, page in enumerate(pages):
        paired = source_spans(page)
        page_pairs.append(paired)
        for index, note in enumerate(page['events']):
            if event_kind(note) == 'UNPITCHED':
                continue
            start, end = source_offset+note['startBeat'], source_offset+note['startBeat']+note['durationBeats']
            if index in paired:
                start, end = source_offset+paired[index]['start'], source_offset+paired[index]['end']
            source_rows.append(dict(start=start, end=end,
                    lane=(*sound_staff(note), tie_pitch(note)), logical='_logicalStaff' in note,
                    tied=note.get('tiedFromPrevious', False), eligible=not note.get('grace', False), note=note))
            source_keys.append((page_index, index))
        source_offset += page['totalBeats']
    source_links = releasing_links(source_rows, lambda row: sound_lanes(row, .125, .04),
            lambda old, row: row['note'].get('glissando') is None and old['note'].get('glissando') is None
            and row['note'].get('guitarEffect', {}) == old['note'].get('guitarEffect', {}))
    prior_keys = {source_keys[current]: source_keys[earlier] for current, earlier in source_links.items()}
    offset = 0.
    section = 0
    for page_index, page in enumerate(pages):
        if page_index and not source_pages_adjacent(pages[page_index-1], page):
            _close_pedal_section(expressions, section)
            section = len(expressions)
        local = page['measureBeats']; starts = [0.]
        for duration in local:
            if not math.isfinite(duration) or not .125 <= duration <= 128:
                raise ValueError('Invalid expressive measure duration')
            starts.append(starts[-1]+duration)
        if not math.isclose(starts[-1], page['totalBeats'], abs_tol=1e-6):
            raise ValueError('Expressive page extent disagrees with its measures')
        physical = page.get('sourcePage', page_index)
        paired = page_pairs[page_index]
        exclusions = _pass_exclusions(page, len(beats))
        note_ids = [f'note:{physical}:{index}' for index in range(len(page['events']))]
        for index, note in sorted(enumerate(page['events']), key=lambda entry: (entry[1]['startBeat'], entry[0])):
            identifier = note_ids[index]
            start, end = offset+note['startBeat'], offset+note['startBeat']+note['durationBeats']
            if index in paired:
                start, end = offset+paired[index]['start'], offset+paired[index]['end']
            if not math.isfinite(start) or not math.isfinite(end) or start < offset or end <= start or end > offset+starts[-1]+1e-6:
                raise ValueError('Invalid expressive note span')
            validate_unpitched(note)
            owner = note.get('sourceNoteIndex')
            if '_secondOnlyBar' in note or '_excludedVisit' in note:
                note = dict(note)
                note.pop('_secondOnlyBar', None)
                note.pop('_excludedVisit', None)
            if type(owner) is int and owner in exclusions:
                note = dict(note, _excludedVisit=exclusions[owner])
            if event_kind(note) == 'UNPITCHED':
                old = len(sounds)
                sounds.append(dict(id=identifier, start=start, end=end,
                    staff=note['staffIndex'], count=note['staffCount']))
                payloads.append(dict(note, sourceEventId=identifier))
                aliases[identifier] = old
                continue
            prior = prior_keys.get((page_index, index))
            old = None
            if prior is not None:
                prior_page, prior_index = prior
                prior_physical = pages[prior_page].get('sourcePage', prior_page)
                old = aliases.get(f'note:{prior_physical}:{prior_index}')
            # Compare the attack owner's subdivision, even across unmarked
            # middle heads. A newly printed pulse must get its own interval.
            subdivision = note.get('tremoloBeats', 0)
            if old is not None and subdivision and subdivision != payloads[old].get('tremoloBeats', 0):
                old = None
            if (old is not None and note.get('_slideRelation')
                    and note['_slideRelation'] != payloads[old].get('_slideRelation')):
                old = None
            if old is not None:
                # Joining a sustain removes the intermediate attacks. Keep their proved
                # identities for a later repeat that starts exactly on a written head.
                principal = payloads[old]
                if (revisit and index not in paired and old not in paired_sounds and not subdivision
                        and not principal.get('tremoloBeats')
                        and sound_staff(principal) == sound_staff(note)
                        and not any(row.get('guitarEffect') or row.get('_slideOrigins')
                                    or row.get('_printedCueSilent') or '_excludedVisit' in row
                                    for row in (principal, note))):
                    tied_entries[old, start] = note
                sounds[old]['end'] = max(sounds[old]['end'], end); aliases[identifier] = old
                # Only a wholly cue-owned tied sound can be suppressed.
                if not note.get('_printedCueSilent'):
                    payloads[old].pop('_printedCueSilent', None)
                if note.get('_slideOrigins'):
                    merged = list(payloads[old].get('_slideOrigins', []))
                    merged.extend(origin for origin in note['_slideOrigins'] if origin not in merged)
                    payloads[old]['_slideOrigins'] = merged

            else:
                old = len(sounds); sounds.append(dict(id=identifier, start=start, end=end,
                    staff=note['staffIndex'], count=note['staffCount']))
                payloads.append(dict(note)); aliases[identifier] = old
            if index in paired:
                paired_sounds[old] = dict(paired[index], start=start, end=end)
        column_index = _ColumnIndex(page)
        for supplied in page.get('score', {}).get('expressiveEvents', []):
            if supplied['kind'] not in SUPPORTED:
                continue
            expression = _resolve_pedal(copy.deepcopy(supplied), page, column_index)
            members = _column_members(expression, page, column_index)
            expression['eventId'] = f'page:{page_index}/'+expression['eventId']
            if _rest_owned(expression):
                span = _rest_span(expression, page, column_index)
                expression['start'], expression['end'] = span if span else (None, None)
                expression['scope'] = 'REST' if span else 'UNRESOLVED'
            _resolve_rest_direction(expression, page, column_index)
            if members:
                if expression['kind'] == 'FERMATA':
                    pair_ids = {paired[i]['pair'] for i in members if i in paired}
                    members = sorted(set(members) | {i for i, span in paired.items() if span['pair'] in pair_ids})
                owned = [page['events'][i] for i in members]
                spans = [(paired[i]['start'], paired[i]['end']) if i in paired else
                         (page['events'][i]['startBeat'], page['events'][i]['startBeat']+page['events'][i]['durationBeats']) for i in members]
                start, release = spans[0]
                tempo_onset = expression['kind'] in _TEMPO_ONSET
                if all(not n.get('durationFallback', False) and math.isclose(span[0], start, abs_tol=1e-7)
                       and (tempo_onset or math.isclose(span[1], release, abs_tol=1e-7))
                       for n, span in zip(owned, spans)):
                    breath = expression['kind'] in ('BREATH', 'CAESURA')
                    resolved_start = _anchor(release if breath else start, starts)
                    resolved_end = preserve_end(expression, resolved_start, page)
                    expression['start'] = resolved_start
                    expression['end'] = _anchor(release, starts) if expression['kind'] == 'FERMATA' else resolved_end
                    attack = expression['kind'] in ('SFORZANDO', 'SFORZATO', 'SFORZANDO_PIANO')
                    expression['scope'] = 'NOTE' if expression['kind'] == 'FERMATA' or attack else 'PART' if breath or expression['kind'] in ('PEDAL_DOWN', 'PEDAL_UP') else 'SCORE'
                    if has_open(expression):
                        expression['scope'] = 'UNRESOLVED'
                    if expression['kind'] == 'FERMATA':
                        bindings[expression['eventId']] = {aliases[note_ids[i]] for i in members}
            for field in ('start', 'end'):
                if expression[field] is not None:
                    expression[field]['measureIndex'] += len(beats)
            expressions.append(expression)
        from .source_tempo_clock import rhythmic_changes
        for change in rhythmic_changes(page):
            numeric.append(dict(change, measureIndex=change['measureIndex']+len(beats)))
        directions.extend(_page_directions(page, len(beats)))
        beats.extend(local); offset += starts[-1]
    data = bytearray(struct.pack('>idi', 0x45585031, bpm, len(beats)))
    data += pack_measure_beats(beats)
    data += struct.pack('>i', len(numeric))
    for change in numeric:
        data += struct.pack('>ifdd', change['measureIndex'], change['positionInMeasure'],
                            change['bpm'], change.get('beatUnit', 1))
    data += struct.pack('>i', len(sounds))
    for sound in sounds:
        data += _text(sound['id'])
        data += struct.pack('>ddii', sound['start'], sound['end'], sound['staff'], sound['count'])
    data += struct.pack('>i', len(bindings))
    for identifier, members in bindings.items():
        data += _text(identifier)
        data += struct.pack('>i', len(members))
        for member in sorted(members):
            data += _text(sounds[member]['id'])
    if any(_repeat_witnesses(page) for page in pages):
        directions += _document_route(beats, directions, pages)['recoveredDirections']
    data += encode(directions, expressions, len(beats), TEMPO_MARKING_VERSION)
    want_clock = (source_clocks is not None and bool(directions)
                  and any(e['kind'] in _TEMPO_ONSET for e in expressions)
                  and any(mark.get('direction') for page in pages
                          for mark in page.get('score', {}).get('dynamicChanges', ()) if isinstance(mark, dict)))
    piano = piano and any(e['kind'] in ('PEDAL_DOWN', 'PEDAL_UP') for e in expressions)
    if piano:
        result = _bridge(data, want_clock, piano=True)
    else:
        result = _bridge(data, True) if want_clock else _bridge(data)
    if source_clocks is not None:
        # Source phase excludes fermatas. Keep it separate from performed evidence.
        source_clocks.append(_PlaybackClock(dict(result.pop('sourceClock'), holds=[])) if want_clock else None)
    require_retained_navigation(pages, result.get('navigationOccurrences'))
    clock = _PlaybackClock(result)
    attacks = _AttackIndex(result['attacks'])
    slide_visits = {}
    if any(payload.get('_slideOrigins') for payload in payloads):
        route = result.get('navigationOccurrences')
        if not isinstance(route, list):
            raise ValueError('Continuous slides require explicit performed navigation occurrences')
        source_starts = [0.]
        for value in beats:
            source_starts.append(source_starts[-1]+value)
        previous_source_end = previous_performed_end = None
        visit = None
        for occurrence in route:
            def absolute(anchor):
                return source_starts[anchor['measureIndex']]+anchor['quarterBeatOffset']
            source_start, source_end = absolute(occurrence['start']), absolute(occurrence['end'])
            contiguous = (previous_source_end is not None
                          and previous_source_end == source_start
                          and previous_performed_end == occurrence['performanceStartBeat'])
            if not contiguous:
                visit = f"expression:{slide_group}:{occurrence['occurrenceId']}"
            slide_visits[occurrence['occurrenceId']] = visit
            previous_source_end, previous_performed_end = source_end, occurrence['performanceEndBeat']
    events = []
    excluded = _excluded_visits(result.get('navigationOccurrences') or ())
    for interval in result['notes']:
        payload = payloads[interval['sourceIndex']]
        clipped = interval['clippedEntry']
        if clipped:
            # Never borrow the first attack at a mid-note landing, or round a
            # nearby source note onto a jump. Its own head must start here.
            head = tied_entries.get((interval['sourceIndex'], interval.get('sourceStartBeat')))
            if head is not None:
                payload = head
                clipped = False
        muted = excluded.get(payload.get('_excludedVisit'))
        if muted is not None and interval['navigationOccurrences'][:1] == [muted]:
            continue
        identifier = interval['performanceId']; start, end = interval['startBeat'], interval['endBeat']
        sustained_beats = clock.sustained_beats.get(identifier, ())
        subdivision = payload.get('tremoloBeats', 0)
        if subdivision not in (0, .5, .25, .125, .0625):
            raise ValueError('Unsupported tremolo subdivision')
        # Subdivide the written/performed beat span before integrating tempo. A fixed
        # MIDI subdivision after time conversion adds extra attacks during slowing/holds.
        count = max(1, math.ceil((end-start)/subdivision-1e-8)) if subdivision else 1
        pair = paired_sounds.get(interval['sourceIndex'])
        windows = pulse_windows(pair, start, end, interval['sourceStartBeat']) if pair else (
            (ordinal, start+ordinal*subdivision if subdivision else start,
             min(end,start+(ordinal+1)*subdivision) if subdivision else end) for ordinal in range(count))
        for ordinal, a, b in windows:
            held = any(a < hold <= b+1e-8 if pair else math.isclose(hold, b, abs_tol=1e-8)
                       for hold in sustained_beats)
            start_seconds, end_seconds = clock.seconds(a, True), clock.seconds(b, held)
            note = dict(payload)
            if clipped or subdivision or pair:
                note.pop('_trillUpperMidi', None)
                note.pop('_writtenFigure', None)
            # Only the original attack owns the written accent. A held final
            # stroke keeps its release, while earlier detached strokes still gate.
            if ordinal or clipped:
                note.pop('_writtenEmphasis', None)
            if held or clipped or ((subdivision or pair) and note.get('guitarEffect')):
                note.pop('_articulationGate', None)
            note.update(startBeat=start_seconds*2, durationBeats=(end_seconds-start_seconds)*2,
                        tiedFromPrevious=False, measureIndex=0,
                        performanceId=identifier if not (subdivision or pair) else identifier+f'/tremolo:{ordinal}')
            if note.get('_slideOrigins'):
                occurrences = interval['navigationOccurrences']
                visits = {slide_visits.get(occurrence) for occurrence in occurrences}
                if not occurrences or None in visits or len(visits) != 1:
                    raise ValueError('Continuous slide interval lacks a unique performed visit')
                note['_slideContext'] = dict(visitId=next(iter(visits)),
                    attack=not clipped and ordinal == 0 and not payload.get('tiedFromPrevious', False),
                    clippedEntry=clipped or ordinal != 0,
                    clippedRelease=interval['clippedRelease'] or b != end,
                    held=any(start < hold <= end for hold in sustained_beats))
            if event_kind(note) == 'UNPITCHED':
                note['_unpitchedAttackId'] = identifier
                note['_unpitchedContinuation'] = False
                note['clippedEntry'] = clipped
            if subdivision or pair:
                note['tremoloBeats'] = 0
            if not clipped:
                attack = attacks.at(note['staffIndex'], note['staffCount'], a)
                if attack is not None:
                    note['performanceAttack'] = attack
            events.append(note)
    duration = result['durationSeconds']*2
    controls = [dict(control, beat=clock.seconds(control['beat'], True)*2)
                for control in result['pedalControls']]
    page = dict(events=events, measureBeats=[duration] if duration else [], totalBeats=duration,
                score=dict(tempoChanges=[]), pedalControls=controls)
    pair = (1, 2, 3) if piano and controls else _pedal_pair(pages, result['pedalControls'])
    if pair:
        page['_pedalPair'] = pair
    return page, result


def perform_expressions(document, bpm):
    """Return a fixed-tempo performance document only when supported printed evidence exists."""
    from .staff_layout import playback as bind_staff_lanes
    bound, piano = bind_staff_lanes(document)
    return _perform_expressions(bound, bpm, None, piano)


def _perform_expressions(document, bpm, source_clocks, accompaniment=()):
    pages = document['pages']
    for page in pages:
        for note in page['events']:
            validate_unpitched(note)
        for row in page.get('score', {}).get('rests', []):
            if rest_kind(row) == 'FULL_MEASURE':
                full_measure_span(page, row)
    if not (any(e['kind'] in SUPPORTED or has_open(e) for page in pages for e in page.get('score', {}).get('expressiveEvents', []))
            or any(performance_pairs(page.get('score', {}).get('tremoloSource')) for page in pages)
            or any(mark.get('kind') == 13 and mark.get('details', {}).get('printedText') == '%'
                   for page in pages for mark in page.get('score', {}).get('playbackDirections', []))):
        return None
    pages = _navigation_pages(pages)
    # Use the same arrangement boundaries as ordinary navigation export.
    ranges = arrangement_ranges(pages)
    played, evidence = [], []
    for group in ranges:
        page, result = _perform_one(pages[group['firstPage']:group['pageAfterLast']], bpm,
                                    group['firstPage'], source_clocks,
                                    piano=all(i in accompaniment for i in range(
                                        group['firstPage'], group['pageAfterLast'])))
        played.append(page); evidence.append(result)
    return dict(document, pages=played, expressivePerformance=evidence)
