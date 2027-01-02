# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""MusicXML 4.0 concert-pitch export of the decoded performance (not source engraving)."""
from bisect import bisect_right
from collections import defaultdict
from decimal import Decimal
from fractions import Fraction
from itertools import accumulate
import math
import os
from pathlib import Path
from tempfile import TemporaryDirectory
import xml.etree.ElementTree as ET

from .staff_layout import system_breaks as _system_breaks
from . import printed_pedal_direction
from . import (
    _mixed_staff_layout, articulation_export, beam_export, bow_export, clef_export, cue_caption, fingering_export,
    grace_export, grand_staff_export, guitar_export, harmonic_export, navigation_export, ornament_export,
    parenthesized_note_group, printed_string_export, slide_numbering, spelling_export,
    printed_tab_export, straight_slide, tremolo_export, visual_size,
)
from ._musicxml_elements import (
    emit_note, emit_rest_gap, expression_direction, is_staff_technique,
    metric_pulse as metric_pulse, tempo_mark,
)
from ._musicxml_voice_evidence import (
    paired_rest_spans, accompanied_melody, beamed_upper_line, complete_stem_order, displaced_second_voices, displaced_short_rests, parallel_lower_rest_owners, printed_parallel_sixteenth_voices,
    opposed_tie_origins, opposed_beamed_voices, opposed_unisons, repeated_opposed_quarters, shared_head_voices,
    rest_led_columns, rest_led_continuations, terminal_opposed_quarter_voices, tied_eighth_voices, tied_half_voices,
)
from .beam_source import checked as checked_beams
from .page_extent import bound_estimated_releases, owns_terminal_span
from ._printed_note_marks import PrintedNoteMark
from .fall_off_notation import MARK as FALL_OFF_MARK
from .musicxml_notation import (
    DIVISIONS, duration_parts, element, exact_written_parts as exact_written_parts,
    nested_sextuplets, nested_tuplet_mark, note_type as note_type, ticks, write_inferred_tuplets,
)
from .natural_harmonic_notation import MARK as NATURAL_HARMONIC_MARK
from .printed_chord_export import owns as owns_chord
from .printed_staff_labels import opening_labels, owns as owns_staff_label
from .rest_kinds import rest_kind, full_measure_span
from .typed_events import event_kind, validate_export_event, notation_order, display_position


# Keep the existing MusicXML entry points for callers of the harmonic proofs.
_compound_open_harmonics = harmonic_export.compound_open_harmonics
_shared_artificial_fourths = harmonic_export.shared_artificial_fourths
_terminal_shared_artificial_harmonics = harmonic_export.terminal_shared_artificial_harmonics


_PRINTED_NOTE_MARKS = {
    'NATURAL_HARMONIC': (NATURAL_HARMONIC_MARK, 'retainedNaturalHarmonic'),
    'FALL_OFF': (FALL_OFF_MARK, 'retainedFallOff'),
}


_LEFT_HAND_PIZZICATO = PrintedNoteMark(
    'UNRESOLVED_DIRECTION', 'left-hand-pizzicato-note-v1:', 'printed-left-hand-pizzicato',
    qualifier='left-hand-pizzicato', strength='UNSPECIFIED')


_OPPOSED_STEM = PrintedNoteMark(
    'UNRESOLVED_DIRECTION', 'opposed-stem-note-v1:', 'printed-opposed-stem',
    qualifier='opposed-stem', strength='UNSPECIFIED')


_SHARED_UNISON = PrintedNoteMark(
    'UNRESOLVED_DIRECTION', 'shared-unison-note-v1:', 'printed-shared-unison',
    qualifier='shared-unison', strength='UNSPECIFIED')


def _printed_note_binding(mark):
    if mark.get('kind') == _OPPOSED_STEM.kind and mark.get('qualifierText') == _OPPOSED_STEM.qualifier:
        return _OPPOSED_STEM, 'retainedOpposedStem'
    if mark.get('kind') == _SHARED_UNISON.kind and mark.get('qualifierText') == _SHARED_UNISON.qualifier:
        return _SHARED_UNISON, 'retainedSharedUnison'
    kind = mark.get('kind')
    if kind == _LEFT_HAND_PIZZICATO.kind and mark.get('qualifierText') == _LEFT_HAND_PIZZICATO.qualifier:
        return _LEFT_HAND_PIZZICATO, 'retainedLeftHandPizzicato'
    return _PRINTED_NOTE_MARKS.get(kind)


def _printed_note_owners(expression_marks, source_notes):
    note_indexes = {}
    expression_owners = {}
    owner_counts = defaultdict(int)
    for mark_index, mark in enumerate(expression_marks):
        binding = _printed_note_binding(mark)
        if binding is None:
            continue
        notation, _ = binding
        if not notation.matches(mark):
            continue
        if notation in (_LEFT_HAND_PIZZICATO, _SHARED_UNISON, _OPPOSED_STEM):
            symbol = '+' if notation is _LEFT_HAND_PIZZICATO else 'flag' if notation is _OPPOSED_STEM else 'unison'
            evidence = mark.get('evidence')
            if (not isinstance(evidence, list) or len(evidence) != 1
                    or not isinstance(evidence[0], dict) or evidence[0].get('printedText') != symbol):
                continue
        if notation not in note_indexes:
            note_indexes[notation] = notation.index(source_notes)
        owner_index = notation.owner_index(mark, source_notes, note_indexes[notation])
        if owner_index is not None:
            expression_owners[mark_index] = owner_index
            owner_counts[binding[1], owner_index] += 1
    return expression_owners, owner_counts


def _pedal_stop(mark):
    return mark['kind'] == 'PEDAL_UP' or mark.get('_printedPedal', {}).get('type') == 'stop'


def _written_pedal_marks(marks):
    """Keep separate pedal signs distinct from continuous bracket evidence."""
    pending, paired, printed = {}, set(), set()
    def owner(mark):
        return mark.get('_sourceSection', 0), mark.get('staffCount'), mark.get('staffIndex')

    def is_glyph(mark):
        return (mark.get('targetEventId') or '').startswith('pedal-glyph-column-v1:')

    # A sign belongs to a line only at an unambiguous, matching endpoint.
    endpoints = defaultdict(list)
    for mark in marks:
        if (mark['kind'] in ('PEDAL_DOWN', 'PEDAL_UP')
                and (is_glyph(mark) or (mark.get('targetEventId') or '').startswith('pedal-hooks-v1:'))):
            key = owner(mark), mark['startTick'], mark['kind']
            endpoints[key].append(mark)
    combined = {id(mark) for group in endpoints.values()
                if len(group) == 2 and is_glyph(group[0]) != is_glyph(group[1]) for mark in group}

    for mark in marks:
        kind = mark['kind']
        if kind not in ('PEDAL_DOWN', 'PEDAL_UP'):
            continue
        staff = owner(mark)
        if not is_glyph(mark):
            if not (mark.get('targetEventId') or '').startswith('expression-column:'):
                pending.pop(staff, None)
            continue
        if kind == 'PEDAL_DOWN':
            printed.add((staff, mark['startTick']))
            if id(mark) not in combined:
                pending[staff] = mark
        else:
            start = pending.pop(staff, None)
            if id(mark) not in combined and start is not None and start['startTick'] < mark['startTick']:
                paired.update((id(start), id(mark)))

    for mark in marks:
        if mark['kind'] in ('PEDAL_DOWN', 'PEDAL_UP'):
            if id(mark) in combined:
                if not is_glyph(mark):
                    yield dict(mark, _signedPedalLine=True)
                continue
            if is_glyph(mark):
                yield dict(mark, _pairedPedalGlyph=id(mark) in paired)
                continue
            if (mark['kind'] == 'PEDAL_DOWN'
                    and (mark.get('targetEventId') or '').startswith('expression-column:')
                    and (owner(mark), mark['startTick']) in printed):
                label = next((e['printedText'] for e in mark.get('evidence', []) if e.get('printedText')), '')
                if label.strip().lower() in ('ped', 'ped.'):
                    continue
        yield mark


def _number_directions(marks):
    from .printed_tempo_spans import SOURCE, GRADUAL
    hairpins, dashes = {}, {}
    for mark in marks:
        if mark.get('_hairpin'):
            pool = hairpins.setdefault(mark.get('staffIndex', 0), {})
            field, label = '_hairpinNumber', 'hairpins'
        elif (mark['kind'] in GRADUAL and mark.get('endTick') is not None
              and mark['endTick'] > mark['startTick']
              and any(e.get('sourceId') == SOURCE for e in mark.get('evidence', []))):
            pool, field, label = dashes, '_dashNumber', 'printed tempo extensions'
        else:
            continue
        number = next((n for n in range(1, 17) if pool.get(n, -1) <= mark['startTick']), None)
        if number is None:
            raise ValueError(f'Too many overlapping {label}')
        mark[field] = str(number)
        pool[number] = mark['endTick']


def _bind_glissandos(notes):
    sources = [n for n in notes if not n.get('grace') and n.get('glissando') is not None]
    if not sources:
        return
    attacks = defaultdict(list)
    for n in notes:
        if not n.get('grace'):
            attacks[n['start']].append(n)
    claims = defaultdict(list)
    for source in sources:
        gliss = source['glissando']
        if (not isinstance(gliss, dict) or gliss.get('style') != 'white_keys'
                or type(gliss.get('targetMidi')) is not int or not 0 <= gliss['targetMidi'] <= 127):
            raise ValueError('Unsupported glissando notation')
        candidates = [n for tick in range(source['end']-2, source['end']+3)
                      for n in attacks.get(tick, ()) if n['start'] > source['start']
                      and n.get('_sourceSection') == source.get('_sourceSection')
                      and n.get('staffCount', 1) == source.get('staffCount', 1)]
        if any(event_kind(n) != 'PITCHED' for n in candidates):
            continue
        targets = [n for n in candidates if n['midi'] == gliss['targetMidi']]
        if len(targets) == 1:
            claims[targets[0]['sourceIdentity']].append((source, targets[0]))
    for token, pairs in claims.items():
        if len(pairs) == 1:
            source, target = pairs[0]
            source['gliss_start'] = target['gliss_stop'] = token + 1


def _chord_stem(chord):
    stems = {tone['retainedStemDirection'] for tone in chord if tone['retainedStemDirection']}
    return stems.pop() if len(stems) == 1 else 0


def _tempo_tick(mark, bar):
    """One written clock for tempo directions and initial playback resets."""
    if '_writtenBarOffset' in mark:
        return mark['_writtenBarOffset']
    onset = mark.get('_sourceTempoOnset')
    return ticks(onset) if onset is not None else round(bar['length'] * mark['positionInMeasure'])


def _split_signature_rows(rows, continuations, fields):
    """Only the effective headers on a joined bar must have unique written values."""
    changes, conflicts = {}, set()
    for row in rows:
        bar = row['measureIndex']
        previous = changes.get(bar)
        if previous is not None and any(previous[key] != row[key] for key in fields):
            conflicts.add(bar)
        changes[bar] = row
    if conflicts:
        ordered = sorted(changes)
        for second in continuations:
            prior = bisect_right(ordered, second - 1) - 1
            if second in conflicts or (prior >= 0 and ordered[prior] in conflicts):
                raise ValueError('MusicXML system continuation has conflicting signatures')
        for bar in conflicts:
            del changes[bar]
    return changes


def _printed_meter_bars(score, meters, count):
    from .signature_context import bounded_meter_readings
    if not meters:
        return {}
    choices = defaultdict(set)
    symbols = defaultdict(set)
    for row, symbol in bounded_meter_readings(score, count):
        choices[row['measure']].add((row['numerator'], row['denominator']))
        symbols[row['measure']].add(symbol)
    return {bar: next(iter(symbols[bar])) if len(symbols[bar]) == 1 else ''
            for bar, meter in meters.items()
            if choices.get(bar) == {(meter['numerator'], meter['denominator'])}}


def _join_printed_measures(bars, continuations, full_rests, rest_groups):
    """Project verified system fragments after resolving their physical source anchors."""
    full = {rest['barIndex'] for rest in full_rests}
    for group in rest_groups:
        full.update(range(group['firstBar'], group['firstBar'] + group['measureCount']))
    projected, physical_to_output = [], []
    for i, bar in enumerate(bars):
        if i not in continuations:
            projected.append(bar)
        else:
            first = projected[-1]
            if (i - 1 in full or i in full or bar['resetTempo']
                    or first['meter'] != bar['meter'] or first['key'] != bar['key']):
                raise ValueError('MusicXML system continuation changes the written measure context')
            length = first['length'] + bar['length']
            if length > ticks(first['meter'][0] * 4 / first['meter'][1]):
                raise ValueError('MusicXML system continuation exceeds the written meter')

            def tempo_at(tempo, physical):
                if '_writtenBarOffset' in tempo:
                    return tempo
                onset = _tempo_tick(tempo, physical)
                return dict(tempo, _writtenBarOffset=physical['start'] - first['start'] + onset)

            projected[-1] = dict(first, length=length, joined=True, rightBarline=bar.get('rightBarline'),
                                 rightRepeat=bar['rightRepeat'], endingStop=bar['endingStop'],
                                 navigation=first.get('navigation', []) + bar.get('navigation', []), tempos=[
                *(tempo_at(tempo, first) for tempo in first['tempos']),
                *(tempo_at(tempo, bar) for tempo in bar['tempos']),
            ])
        physical_to_output.append(len(projected) - 1)
    for rest in full_rests:
        rest['barIndex'] = physical_to_output[rest['barIndex']]
    for group in rest_groups:
        group['firstBar'] = physical_to_output[group['firstBar']]
    return projected, physical_to_output


def _bound_duration(event, pulse, duration, grids):
    numerator = (DIVISIONS >> pulse['beamCount']) * pulse['normal']
    if numerator % pulse['actual'] == 0:
        return duration * pulse['actual'] == numerator
    placement = event.get('writtenPlacement')
    length = numerator / pulse['actual'] / DIVISIONS
    if (not isinstance(placement, dict) or placement.get('principalIndex') != -1
            or event.get('durationFallback') or duration != round(length * DIVISIONS)
            or abs(placement['durationBeats'] - length) >= 1e-9
            or abs(event['durationBeats'] - length) >= 1e-9):
        return False
    at = placement['onsetBeats']
    for beat, count, split in grids:
        column = (at - beat) * count
        if 0 <= column < count and abs(column - round(column)) < 1e-8:
            units = 1 if round(column) < split else 2
            if abs(length * count - units) < 1e-8 and round(column) % units == 0:
                return True
    return False


def _irregular_pulses(page):
    """Retain exact written subdivisions when rounding to ticks loses precision."""
    columns = defaultdict(set)
    for event in page['events']:
        p = event.get('writtenPlacement')
        if not isinstance(p, dict) or p.get('principalIndex') != -1 or event.get('durationFallback'):
            continue
        length, onset = p.get('durationBeats'), p.get('onsetBeats')
        if (type(length) not in (int, float) or not 1 / 64 <= length < 1
                or type(onset) not in (int, float) or not 0 <= onset < 128):
            continue
        count = round(1 / length)
        if DIVISIONS % count == 0 or abs(length * count - 1) > 1e-8:
            continue
        column = round(onset * count)
        if abs(onset * count - column) > 1e-8:
            continue
        beat, index = divmod(column, count)
        columns[event['measureIndex'], event['staffIndex'], beat, count].add(index)
    # Chords do not count as multiple observations. Allow a single silent pulse.
    for (bar, staff, beat, count), indices in columns.items():
        if len(indices) >= count - 1:
            yield bar, staff, beat, count, count
            continue
        # A continuous fast prefix may close with repeated double-length
        # attacks. Demand complete coverage including every slower endpoint.
        split = len(indices)
        if (split >= 32 and not (split % 2 or count % 2) and 4 <= count - split <= 8
                and indices == set(range(split))
                and columns.get((bar, staff, beat, count // 2)) == set(range(split // 2, count // 2))):
            yield bar, staff, beat, count, split


def _exact_pulse_measure(measure, pulses):
    """Rebase every voice on the same rational endpoints, including rests/backups."""
    divisions = measure.find('attributes/divisions')
    if (divisions is None or divisions.text != str(DIVISIONS)
            or any('make-time' in node.attrib
                   or 'divisions' in node.attrib or 'attack' in node.attrib
                   or 'release' in node.attrib for node in measure.iter())):
        return
    grid = {}
    for beat, count, split in pulses:
        for i in range(1, count):
            if i > split and i % 2:
                continue
            point = Fraction(beat * count + i, count)
            tick = round(point * DIVISIONS)
            for nearby in (tick - 1, tick, tick + 1):
                if grid.setdefault(nearby, point) != point:
                    return
    spans = []
    offsets = []
    unsupported_offsets = set(measure.iter('offset'))
    cursor = previous = 0
    for node in measure:
        offset = node.find('offset')
        if offset is not None:
            # Direction and harmony offsets are relative to the current
            # MusicXML cursor, including directions between written notes.
            if node.tag not in ('direction', 'harmony'):
                return
            offsets.append((offset, cursor, cursor + int(offset.text)))
            unsupported_offsets.discard(offset)
        duration = node.find('duration')
        if duration is None:
            continue
        chord = node.find('chord') is not None
        start = previous if chord else cursor
        end = start + int(duration.text) * (-1 if node.tag == 'backup' else 1)
        spans.append((node, start, end))
        if not chord:
            previous, cursor = start, end
    if any(offset.text != '0' for offset in unsupported_offsets):
        return
    points = {tick: grid.get(tick, Fraction(tick, DIVISIONS))
              for _, start, end in spans for tick in (start, end)}
    # A short rounded duration can leave one tick of padding before the next
    # attack. Only anonymous rest padding may disappear at a shared endpoint.
    padding = [node for node, start, end in spans if points[start] == points[end]]
    if any(node.tag != 'note' or node.findtext('duration') != '1'
           or node.find('rest') is None or node.find('rest').attrib
           or any(child.tag not in ('rest', 'duration', 'voice', 'staff') for child in node)
           for node in padding):
        return
    if not set(grid.values()).issubset(points.values()):
        return
    for _, start, end in offsets:
        for tick in (start, end):
            points.setdefault(tick, grid.get(tick, Fraction(tick, DIVISIONS)))
    scale = math.lcm(*(point.denominator for point in points.values()))
    if scale > 16383:
        return
    divisions.text = str(scale)
    for offset, start, end in offsets:
        offset.text = str((points[end] - points[start]) * scale)
    for node, start, end in spans:
        if points[start] == points[end]:
            measure.remove(node)
        else:
            node.find('duration').text = str(abs(points[end] - points[start]) * scale)


def _part_tie_links(notes, staff):
    # Only explicit continuations need a release index. Notes crossing a barline
    # are split and tied separately when their fragments are emitted.
    if not any(n.get('tiedFromPrevious') for n in notes):
        return {}
    from .tie_owners import releasing_links, tie_pitch
    # A written unison cannot sustain across a change of sounding interval.
    tie_rows = [dict(start=n['start'], end=n['end'], lane=(staff, tie_pitch(n), n['partShift']),
                     tied=n.get('tiedFromPrevious', False), harmonic=n.get('retainedArtificialHarmonic'),
                     eligible=not n.get('grace', False) and event_kind(n) == 'PITCHED') for n in notes]
    return releasing_links(tie_rows, lambda row: [(row['lane'], 2)],
                           lambda a, b: a['harmonic'] == b['harmonic'])


def write_musicxml(document, path, *, meter=None, key_fifths=None, bpm=None, written_pitch=False):
    """Write uncompressed .musicxml; each decoded staff becomes a concert-pitch part.

    Voices, gap rests and enharmonic spellings are reconstructed. Source geometry
    can supply page and system starts. Printed directions stay in score order.
    Expressive symbols preserve written evidence; preview holds never lengthen notation.
    Opening defaults come from the document, then explicit arguments, then the
    first decoded page. Without this context the defaults are 4/4 and zero fifths.
    """
    score = _ScoreExport(document)
    meter, key_fifths, bpm = _opening_context(score.document, meter, key_fifths, bpm)
    score.collect_pages(meter, key_fifths)
    score.plan_parts()
    for identity in score.staffs:
        score.write_part(identity, bpm)
    score.finish_notation(written_pitch)
    _save_musicxml(score.root, path, score.tab_tunings)


def _opening_context(document, meter, key_fifths, bpm):
    # A standalone decoded page can be exported without its document wrapper.
    # Its decode context is not a printed change or proof for a recovered phrase.
    opening = document['pages'][0] if document['pages'] else {}
    if meter is None:
        meter = opening.get('initialMeter', (4, 4))
    if key_fifths is None:
        key_fifths = opening.get('initialKeyFifths', 0)
    try:
        meter = tuple(document.get('initialMeter', meter))
    except TypeError as exc:
        raise ValueError('Invalid MusicXML initial meter') from exc
    key_fifths = document.get('initialKeyFifths', key_fifths)
    bpm = document.get('initialBpm', 120) if bpm is None else bpm
    if len(meter) != 2 or not all(type(n) is int and 1 <= n <= 32 for n in meter) or meter[1] & (meter[1]-1):
        raise ValueError('Invalid MusicXML initial meter')
    if type(key_fifths) is not int or not -7 <= key_fifths <= 7 or not math.isfinite(bpm) or not 15 <= bpm <= 400:
        raise ValueError('Invalid MusicXML key or tempo')
    return meter, key_fifths, bpm


def _first_measure_number(document):
    first_number = 1
    for page in document['pages']:
        if not page['measureBeats']:
            continue
        score = page['score']
        first = score.get('firstMeasureNumber', 0)
        if type(first) is int:
            first_number = max(1, first)
            if score.get('openingPickup') is True and 0 <= first <= 1:
                first_number = 0
        break
    return first_number


class _ScoreExport:
    """Own the written clock and notation evidence for one export.

    Keep physical bar indices until every part has been written. Page-local
    event identities become score-wide offsets during collection. Staff joins
    and pitch spelling need the complete tree and run only once at the end.
    """

    def __init__(self, document):
        from .boundary_ties import resolve_boundary_ties
        from .staff_layout import accompaniment_pages, has_braced_accompaniment, named_entry

        self.entering = named_entry(document)
        self.accompaniment = accompaniment_pages(document)
        self.braced_accompaniment = has_braced_accompaniment(document)
        for page in document['pages']:
            for event in page['events']:
                validate_export_event(event, require_staff=False)
            for row in page.get('score', {}).get('rests', []):
                if rest_kind(row) == 'FULL_MEASURE':
                    full_measure_span(page, row)
        document = resolve_boundary_ties(bound_estimated_releases(document), align_braced_clock=True)
        from .printed_tempo_spans import resolve_pages
        self.document = dict(document, pages=resolve_pages(document['pages'], copy_input=False))
        self.single_shared_direction = grand_staff_export.has_complete_pair(self.document['pages'])
        from .navigation import tempo_restart_pages
        self.tempo_restarts = tempo_restart_pages(self.document['pages'])
        from . import slur_export
        self.retained_slurs = slur_export.retained_spans(self.document['pages'], include_candidates=True)
        self.confirmed_slurs_by_start = defaultdict(list)
        candidate_slur_ids = {span['id'] for page in self.document['pages']
                              for span in (page.get('score', {}).get('slurSource') or {}).get('candidates', [])}
        for span, start, end in self.retained_slurs:
            if span['id'] not in candidate_slur_ids:
                self.confirmed_slurs_by_start[start].append(end)
        self.retained_slur_ties = set()
        self.requested_slur_owners = {owner for _, a, b in self.retained_slurs for owner in (a, b)}
        self.slur_attacks = {}
        self.exact_pulses = defaultdict(set)
        self.printed_string_attacks = {}
        self.printed_string_count = 0
        self.first_number = _first_measure_number(self.document)
        self.bow_position_directions, self.string_continuations = [], []
        self.bars, self.events, self.expressions, self.full_rests, self.literal_rests = [], [], [], [], []
        self.printed_rest_groups = []
        self.printed_triplets = []
        self.printed_beams = []
        self.staff_beam_runs = []
        self.continuations = set()
        self.octave_owned = {}
        self.accidental_source_marks = set()
        self.octave_measure_pages = {}
        self.octave_system_starts = set()
        self.printed_octaves = []
        from .part_pitch import intervals
        self.part_maps = [intervals(page) for page in self.document['pages']]
        self.roster = grand_staff_export.roster_pages(self.document['pages'])
        self.tab_tunings = set()

    def physical_staff(self, row):
        if self.entering and row.get('staffCount') == 3:
            return row['staffIndex'] + 1, 4
        if row.get('sourcePageIndex') in self.accompaniment:
            return _mixed_staff_layout.accompaniment_lane(row)
        return _mixed_staff_layout.physical_lane(row)

    def collect_pages(self, meter, key_fifths):
        """Project page clocks, notes, rests and directions onto one timeline."""
        from . import octave_shift_export
        from .navigation import (source_pages_adjacent, _OMIT_SECOND, _pass_exclusions,
                                 _SECOND_ONLY, _BOTTOM_NOTE_SECOND_ONLY)
        from .printed_tempo_spans import preserve_end, GRADUAL
        from .signature_context import openings

        parenthesis_level_ends = [float("-inf")] * 17
        offset = 0
        # Older guides cannot distinguish explicit defaults from inferred fallback.
        # Preserve their export contract. New guides carry each axis independently.
        implicit = self.document.get('implicitSignatureDefaults', ())
        self.evidence = None
        if implicit:
            self.evidence = openings(
                self.document['pages'], None if 'key' in implicit else key_fifths,
                None if 'meter' in implicit else meter, evidence_only=True)
        section = 0
        previous_number = 0
        pages = openings(self.document['pages'], key_fifths, meter)
        for page_index, (page, current_key, current_meter) in enumerate(pages):
            score = page['score']
            if self.evidence is not None:
                _, checked_key, checked_meter = next(self.evidence)
            else:
                checked_key, checked_meter = current_key, current_meter
            # Even without a tempo map, a printed restart closes the previous arrangement.
            # Match ScorePageTimeline.restart: equal numbers and forward jumps alone do not.
            number = score.get('firstMeasureNumber', 0)
            if type(number) is not int or number < 0:
                number = 0
            if page_index and (page_index in self.tempo_restarts or number == 1 or 0 < number < previous_number
                               or not source_pages_adjacent(self.document['pages'][page_index-1], page)):
                section += 1
            previous_number = number
            tuning, paired_tab_frets = printed_tab_export.read(page)
            if page['measureBeats']:
                self.tab_tunings.add(tuning)
            local_start = 0
            first_bar = len(self.bars)
            first_expression = len(self.expressions)
            continuation_rows = page.get('printedMeasureContinuations', [])
            if not isinstance(continuation_rows, list) or any(
                    type(i) is not int or not 1 <= i < len(page['measureBeats'])
                    for i in continuation_rows) or len(set(continuation_rows)) != len(continuation_rows):
                raise ValueError('Invalid MusicXML system continuation index')
            if continuation_rows:
                regions = score.get('measures', [])
                if (len(regions) != len(page['measureBeats'])
                        or any(not 0 <= regions[i-1].get('bottom', -1)
                               < regions[i].get('top', -1) <= 1 for i in continuation_rows)):
                    raise ValueError('MusicXML system continuation requires successive systems')
                self.continuations.update(first_bar + i for i in continuation_rows)
            from . import multi_rest_wire
            for group in multi_rest_wire.checked_score(score):
                self.printed_rest_groups.append(dict(group, firstBar=first_bar+group['firstMeasureIndex'],
                                                sourcePageIndex=page_index))
            from . import source_tempo_clock
            keys = _split_signature_rows(
                score.get('keyChanges', []), continuation_rows, ('fifths',))
            meters = _split_signature_rows(
                score.get('meterChanges', []), continuation_rows, ('numerator', 'denominator'))
            printed_meters = _printed_meter_bars(score, meters, len(page['measureBeats']))
            tempos_by_measure = defaultdict(list)
            for change, onset in source_tempo_clock.timed_changes(page):
                tempos_by_measure[change['measureIndex']].append(dict(change, _sourceTempoOnset=onset))
            forward_repeats, backward_repeats = navigation_export.repeat_barlines(score, page['measureBeats'])
            if any(edge in forward_repeats or edge in backward_repeats for edge in continuation_rows):
                raise ValueError('MusicXML system continuation conflicts with a printed repeat boundary')
            barline_rows = page.get('printedBarlineStyles', [])
            barline_styles = {}
            if not isinstance(barline_rows, list):
                raise ValueError('Invalid MusicXML printed barline styles')
            for row in barline_rows:
                if (not isinstance(row, dict) or type(row.get('measureIndex')) is not int
                        or not 0 <= row['measureIndex'] < len(page['measureBeats'])
                        or row['measureIndex'] in barline_styles
                        or row.get('style') not in ('light-light', 'light-heavy')
                        or row['measureIndex'] + 1 in continuation_rows):
                    raise ValueError('Invalid MusicXML printed barline style ownership')
                barline_styles[row['measureIndex']] = row['style']
            # Source anchors use the unrounded beat clock, separate from bar lengths in ticks.
            measure_starts = list(accumulate(page['measureBeats'], initial=0))
            for first, last, staff, count, shift, bounds in octave_shift_export.retained(page, continuation_rows):
                self.printed_octaves.append((first_bar + first, first_bar + last, staff, count, shift, bounds))
            count = len(page['measureBeats'])
            ending_starts, ending_stops = navigation_export.endings(
                score, count, continuation_rows, page['measureBeats'])
            systems = _system_breaks(score, count)
            # The octave direction returns to the left edge of the next system.
            # A vertical gap by itself also occurs between staggered staves.
            regions = score.get('measures') or ()
            octave_returns = set()
            for index in systems:
                left, prior = regions[index].get('left'), regions[index-1].get('left')
                if type(left) in (int, float) and type(prior) in (int, float) and 0 <= left < prior <= 1:
                    octave_returns.add(index)
            for index, beats in enumerate(page['measureBeats']):
                length = ticks(beats)
                if length <= 0:
                    raise ValueError('MusicXML measure duration must be positive')
                if index in keys:
                    current_key = checked_key = keys[index]['fifths']
                if index in meters:
                    change = meters[index]
                    current_meter = checked_meter = (change['numerator'], change['denominator'])
                bar = dict(start=offset+local_start, length=length, meter=current_meter, key=current_key,
                           sourcePageIndex=page_index, sourceBar=index, systemBreak=index in systems,
                           provisionalKey=checked_key != current_key, provisionalMeter=checked_meter != current_meter,
                           printedMeter=index in printed_meters, timeSymbol=printed_meters.get(index),
                           octaveReturn=index in octave_returns,
                           endingStart=ending_starts.get(index), endingStop=ending_stops.get(index+1),
                           leftRepeat=index in forward_repeats, rightRepeat=backward_repeats.get(index + 1),
                           resetTempo=index == 0 and page_index in self.tempo_restarts,
                           tempos=tempos_by_measure.get(index, []))
                if index in barline_styles:
                    bar['rightBarline'] = barline_styles[index]
                self.bars.append(bar)
                local_start += length
            navigation_export.bind_page(self.document['pages'], page_index, self.bars[first_bar:])
            for index, chords in harmonic_export.written_open_harmonics(
                    page, measure_starts, continuation_rows, self.bars[first_bar:]).items():
                self.bars[first_bar + index]['writtenOpenHarmonics'] = chords
            for row in score.get('rests', []):
                if rest_kind(row) == 'FULL_MEASURE':
                    bar_index = first_bar+row['measureIndex']
                    bar = self.bars[bar_index]
                    self.full_rests.append(dict(row, barIndex=bar_index, sourcePageIndex=page_index,
                                           start=bar['start'], end=bar['start']+bar['length'],
                                           restIdentity=len(self.full_rests), releaseSymbols=[]))
            # Literal rest columns retain their written subdivisions in proved silence slots.
            from .performance import _ColumnIndex, _rest_column_span
            column_index = _ColumnIndex(page)
            for row in score.get('rests', []):
                if rest_kind(row) != 'LITERAL' or not all(key in row for key in
                        ('measureIndex', 'staffIndex', 'staffCount', 'positionInMeasure', 'durationBeats')):
                    continue
                m = row['measureIndex']
                if not isinstance(m, int) or not 0 <= m < len(page['measureBeats']):
                    continue
                self.bars[first_bar+m].setdefault('restColumns', []).append(row)
                span = _rest_column_span(page, m, row['staffIndex'], row['staffCount'],
                                         row['positionInMeasure'], 0, column_index, printed_tail_prefix=True)
                if span is None:
                    continue
                bar = self.bars[first_bar+m]
                start = bar['start']+ticks(span[0]['quarterBeatOffset'])
                end = bar['start']+ticks(span[1]['quarterBeatOffset'])
                if bar['start'] <= start < end <= bar['start']+bar['length']:
                    self.literal_rests.append(dict(row, start=start, end=end, sourcePageIndex=page_index))
            source_notes = score.get('notes', [])
            groups = self._collect_beams(page, source_notes, first_bar)
            first_event = len(self.events)
            written = grace_export.plan(page, ticks)
            for bar, staff, beat, count, split in _irregular_pulses(page):
                if page_index in self.accompaniment and any(
                        n['staffCount'] == 2 and n['measureIndex'] == bar for n in source_notes):
                    staff += 1
                self.exact_pulses[first_bar + bar, f'P{staff+1}'].add((beat, count, split))
            written_clocks, local_start = self._written_clocks(
                page, source_notes, written, offset, local_start)
            known_rest_spans = {(r['start'], r['end'], r['staffIndex'], r['staffCount']) for r in self.literal_rests}
            page_bars = [dict(row, start=row['start']-offset) for row in self.bars[first_bar:]]
            for rest in (*displaced_short_rests(page, source_notes, written_clocks, page_bars),
                         *rest_led_columns(page, source_notes, written_clocks, page_bars)):
                shift = dict(rest, start=rest['start']+offset, end=rest['end']+offset,
                             sourcePageIndex=page_index)
                identity = (shift['start'], shift['end'], shift['staffIndex'], shift['staffCount'])
                if identity not in known_rest_spans:
                    self.literal_rests.append(shift)
                    known_rest_spans.add(identity)
            paired_tremolos = tremolo_export.retained(page)
            printed_accidentals = spelling_export.printed_accidentals(page)
            prefixed_accidentals = spelling_export.cancellation_prefixes(page)
            printed_fingerings = fingering_export.retained(page)
            printed_strings = printed_string_export.retained(page)
            self.printed_string_count += len(printed_strings)
            shared_terminal = harmonic_export.terminal_shared_artificial_harmonics(page, source_notes)
            shared_stopped = {i for i, note in enumerate(page['events'])
                              if note.get('sharedStoppedHarmonicPair') is True}
            shared_offsets = {}
            shared_quarters, shared_quarter_fingers = harmonic_export.shared_artificial_fourths(
                page, source_notes, shared_offsets)
            upstem_bars = harmonic_export.upstem_compound_harmonic_bars(page)
            opening_lower_fingers = {}
            compound_open, fourth_partners, fourth_touches = harmonic_export.compound_open_harmonics(
                page, source_notes, set(shared_terminal) | set(shared_quarters) | shared_stopped,
                upstem_bars, opening_lower_fingers)
            fourth_partners.update(shared_quarters)
            fourth_partners.update(shared_terminal)
            fourth_partners.update(dict.fromkeys(shared_stopped, 'down'))
            independent_open, lower_zeros, mixed_fingers, reversed_stopped = harmonic_export.independent_open_harmonic_quarters(
                page, source_notes, compound_open)
            opening_open, opening_fingers, opening_stop_fingers = harmonic_export.opening_open_harmonics(
                page, source_notes, compound_open, fourth_partners)
            compound_open.update(independent_open)
            compound_open.update(opening_open)
            printed_voice_sides = repeated_opposed_quarters(page, source_notes, written_clocks)
            printed_voice_sides.update(tied_half_voices(page, source_notes, written_clocks))
            printed_voice_sides.update(terminal_opposed_quarter_voices(page, source_notes, written_clocks))
            printed_voice_sides.update(printed_parallel_sixteenth_voices(page, source_notes, written_clocks, groups))
            shared_sides = opposed_unisons(page, source_notes, written_clocks)
            shared_sides.update(beamed_upper_line(page, source_notes, written_clocks, groups, measure_starts))
            shared_sides.update(displaced_second_voices(page, source_notes, written_clocks))
            shared_sides.update(opposed_beamed_voices(page, source_notes, written_clocks, groups, measure_starts))
            shared_sides.update(shared_head_voices(page, source_notes, written_clocks, measure_starts))
            printed_voice_sides.update(shared_sides)
            accompanied = accompanied_melody(page, source_notes, written_clocks, measure_starts)
            printed_voice_sides.update(accompanied)
            parallel_lower_rest = parallel_lower_rest_owners(page, source_notes, written_clocks)
            for note_index, (n, clock) in enumerate(zip(page['events'], written_clocks, strict=True)):
                start, duration, is_grace = clock
                placement = written.get(note_index)
                measure_index = n.get('measureIndex')
                spelling_key = (self.bars[first_bar+measure_index]['key']
                                if type(measure_index) is int and 0 <= measure_index < len(page['measureBeats'])
                                else None)
                spelling = spelling_export.retained(page, note_index, spelling_key,
                                                     printed_accidentals.get(note_index))
                event = dict(
                    n, start=offset + start, end=offset + (start if is_grace else min(local_start, start + duration)),
                    tie_stop=False, tie_start=False,
                    sourceIdentity=len(self.events), _sourceSection=section,
                    partShift=self.part_maps[page_index].get((measure_index, n.get('staffIndex')), (0, 0))[1],
                    tremoloPage=page_index, sourcePageIndex=page_index, retainedClef=clef_export.retained(page, note_index),
                    accompanimentSide=accompanied.get(note_index, 0),
                    sharedVoiceOrder=shared_sides.get(note_index, 0),
                    retainedPrintedVoiceSide=printed_voice_sides.get(note_index, 0),
                    parallelLowerRest=note_index in parallel_lower_rest,
                    retainedArticulations=articulation_export.retained(page, note_index),
                    retainedStemDirection=articulation_export.stem_direction(page, note_index),
                    retainedBow=bow_export.retained(page, note_index),
                    retainedFingering=printed_fingerings.get(note_index),
                    retainedPrintedString=printed_strings.get(note_index),
                    retainedTabFret=paired_tab_frets.get(note_index),
                    retainedVisualSize=visual_size.retained(page, note_index),
                    retainedSpelling=spelling,
                    hasSourceAccidental=note_index in printed_accidentals,
                    retainedAccidental=spelling_export.printed_mark(printed_accidentals, note_index, spelling, prefixed_accidentals),
                    retainedOrnamentFlags=ornament_export.retained(page, note_index),
                    retainedTremolo=paired_tremolos.get(note_index), retainedArpeggio=False, retainedNaturalHarmonic=False,
                    retainedOpposedStem=False, retainedSharedUnison=False, retainedLeftHandPizzicato=False)
                self.events.append(event)
                owner = n.get('sourceNoteIndex')
                actual, normal = n.get('tupletActualNotes'), n.get('tupletNormalNotes', 1)
                tuplet_source = source_notes[owner] if type(owner) is int and 0 <= owner < len(source_notes) else {}
                event['crossedSixteenth'] = (
                    owner == note_index and n.get('staffCount') == 2 and not is_grace
                    and not n.get('durationFallback') and duration == DIVISIONS // 4
                    and tuplet_source.get('crossStaffBeam') is True and tuplet_source.get('beamCount') == 2
                    and all(k in n and n[k] == tuplet_source.get(k)
                            for k in ('measureIndex', 'staffIndex', 'staffCount')))
                piano_head = (
                    tuplet_source if n.get('staffCount') == 2
                    and owner == note_index and len(source_notes) == len(page['events'])
                    and all(k in n and n[k] == tuplet_source.get(k)
                            for k in ('measureIndex', 'staffIndex', 'staffCount')) else None)
                event['retainedPianoHead'] = piano_head if n.get('staffIndex') == 0 else None
                event['retainedTieHead'] = piano_head
                pulse = n.get('boundedBeamPulse')
                if pulse is not None:
                    if (not isinstance(pulse, dict) or set(pulse) != {'beamCount', 'actual', 'normal'}
                            or any(type(value) is not int for value in pulse.values())
                            or pulse['beamCount'] not in (2, 4)
                            or not 1 <= pulse['normal'] < pulse['actual'] <= DIVISIONS
                            or not tuplet_source or tuplet_source.get('beamCount') != pulse['beamCount']
                            or tuplet_source.get('augmentationDots') != 0 or tuplet_source.get('tupletDivisor') != 1
                            or not _bound_duration(n, pulse, duration, self.exact_pulses.get(
                                (first_bar + measure_index, f"P{n['staffIndex']+1}"), ()))):
                        raise ValueError('Unbound normalized beam-note duration')
                    # Round endpoints together so a fractional tick cannot create
                    # an overlap or padding rest between adjacent beam notes.
                    if (DIVISIONS >> pulse['beamCount']) * pulse['normal'] % pulse['actual']:
                        at = n['writtenPlacement']['onsetBeats']
                        length = n['writtenPlacement']['durationBeats']
                        event['end'] = event['start'] + ticks(at + length) - ticks(at)
                event['retainedTupletRatio'] = (
                    actual in (2, 3, 4, 5, 6, 7, 9) and actual != normal
                    and (tuplet_source.get('tupletDivisor', actual), tuplet_source.get('tupletNormalNotes', normal))
                    == (actual, normal)
                    and not n.get('durationFallback') and note_index not in paired_tremolos)
                third = n.get('artificialHarmonicThird') is True
                beamed_fourth = n.get('beamedArtificialHarmonicFourth') is True
                if beamed_fourth and n.get('artificialHarmonicFourth') is not True:
                    raise ValueError('Beamed artificial fourth is missing its stopped head')
                if n.get('closingHarmonicQuarter') is True:
                    source = source_notes[note_index] if 0 <= note_index < len(source_notes) and owner == note_index else None
                    if (source is None or n.get('artificialHarmonicFourth') is not True or beamed_fourth or third
                            or n.get('artificialHarmonicFifth') is True
                            or not harmonic_export.ordinary_compound_quarter(source) or n.get('durationBeats') != 1
                            or source.get('staffIndex') != 0 or source.get('staffCount') != 1
                            or type(measure_index) is not int or not 0 <= measure_index < len(page['measureBeats'])
                            or page['measureBeats'][measure_index] != 1
                            or n.get('startBeat') != sum(page['measureBeats'][:measure_index])
                            or sum(event['measureIndex'] == measure_index for event in page['events']) != 1):
                        raise ValueError('Closing harmonic requires an isolated written quarter')
                if n.get('closingHarmonicHalf') is True:
                    source = source_notes[note_index] if 0 <= note_index < len(source_notes) and owner == note_index else None
                    if (source is None or n.get('artificialHarmonicFourth') is not True or beamed_fourth or third
                            or n.get('artificialHarmonicFifth') is True or n.get('durationBeats') != 2
                            or source.get('unbeamedDurationBeats') != 2 or source.get('beamCount') != 0
                            or source.get('stemDirection') != 1 or source.get('staffIndex') != 0
                            or source.get('staffCount') != 1 or source.get('tupletDivisor', 1) != 1
                            or any(source.get(k) for k in ('augmentationDots','crossStaffBeam','articulations',
                                                          'tiedFromPrevious','boundaryTies'))):
                        raise ValueError('Closing harmonic half requires a shared upstem and a complete half note')
                if n.get('stemlessWholeArtificialHarmonicFourth') is True:
                    source = source_notes[note_index] if 0 <= note_index < len(source_notes) and owner == note_index else None
                    if (source is None or n.get('artificialHarmonicFourth') is not True or third or beamed_fourth
                            or n.get('artificialHarmonicFifth') is True or n.get('durationBeats') != 4
                            or source.get('unbeamedDurationBeats') != 4 or source.get('beamCount') != 0
                            or source.get('stemDirection') != 0 or source.get('tupletDivisor', 1) != 1
                            or any(source.get(k) for k in ('augmentationDots','crossStaffBeam',
                                                          'tiedFromPrevious','boundaryTies'))):
                        raise ValueError('Stemless harmonic fourth requires one complete written whole note')
                if 'printedHarmonicTouchAccidental' in n and not beamed_fourth:
                    raise ValueError('Printed touching accidental requires an owned beamed fourth')
                if third or n.get('artificialHarmonicFourth') is True or n.get('artificialHarmonicFifth') is True:
                    source = (source_notes[owner]
                              if type(owner) is int and owner == note_index and 0 <= owner < len(source_notes)
                              else None)
                    engraved = harmonic_export.closed_artificial_spelling(n, source, third)
                    event['retainedArtificialHarmonic'] = engraved
                    if beamed_fourth:
                        event['retainedHarmonicTouchAccidental'] = harmonic_export.beamed_fourth_spelling(n, source, engraved)
                        event['retainedBeamedHarmonicStem'] = 'up' if source['stemDirection'] == 1 else 'down'
                        if 'compoundHarmonicFingering' in n:
                            event['retainedCompoundHarmonicFingering'] = harmonic_export.compound_harmonic_fingering(
                                n, False, 'above')
                    if (beamed_fourth or note_index in shared_terminal or n.get('sharedDownstemHarmonicQuarter') is True
                            or (note_index in shared_quarters and third and source.get('writtenAccidental') == -2)):
                        event['retainedAccidental'] = spelling_export.printed_mark(
                            printed_accidentals, note_index, engraved[0], prefixed_accidentals)
                if n.get('beamedOpenStringHarmonic') is True:
                    if (note_index in compound_open or note_index >= len(source_notes)
                            or event.get('retainedArtificialHarmonic')):
                        raise ValueError('Short open-string harmonic has a competing written role')
                    event['retainedCompoundOpenHarmonic'] = harmonic_export.beamed_open_string_spelling(
                        n, note_index, source_notes[note_index], spelling_key)
                    event['retainedBeamedOpenStem'] = (
                        'up' if source_notes[note_index]['stemDirection'] == 1 else 'down')
                elif note_index in compound_open:
                    event['retainedCompoundOpenHarmonic'] = compound_open[note_index]
                if note_index in fourth_partners:
                    event['retainedCompoundFourthStem'] = fourth_partners[note_index]
                if note_index in fourth_touches:
                    stem, lower = fourth_touches[note_index]
                    event['retainedCompoundFourthTouchStem'] = stem
                    if lower:
                        event['retainedCompoundFourthLowerZero'] = True
                if note_index in upstem_bars:
                    natural = note_index in compound_open
                    if natural:
                        _, lower = fourth_touches[note_index]
                    else:
                        lower = n.get('artificialHarmonicFifth') is not True
                    finger_side = 'below' if lower else 'above'
                    event['retainedCompoundHarmonicFingering'] = harmonic_export.compound_harmonic_fingering(
                        n, natural, finger_side)
                if note_index in opening_lower_fingers:
                    pair = opening_lower_fingers[note_index]
                    if pair is None:
                        event['retainedNaturalHarmonicWithoutZero'] = True
                    else:
                        event['retainedCompoundHarmonicFingering'] = pair
                if note_index in shared_quarter_fingers:
                    event['retainedCompoundHarmonicFingering'] = shared_quarter_fingers[note_index]
                if shared_offsets.get(note_index):
                    event['retainedHarmonicHeadOffset'] = shared_offsets[note_index]
                if note_index in opening_open:
                    event['mixedHarmonicQuarter'] = True
                    event['retainedMixedHarmonicStem'] = 'up'
                    if note_index in opening_fingers:
                        event['retainedMixedHarmonicFingering'] = opening_fingers[note_index]
                if note_index in opening_stop_fingers:
                    event['retainedCompoundHarmonicFingering'] = opening_stop_fingers[note_index]
                if n.get('mixedHarmonicQuarter') is True:
                    event['mixedHarmonicQuarter'] = True
                    if note_index in independent_open and source_notes[note_index].get('stemDirection') == 1:
                        event['retainedMixedHarmonicStem'] = 'up'
                    event['mixedHarmonicLowerZero'] = note_index in lower_zeros
                    engraved_harmonic = event.get('retainedArtificialHarmonic') or event.get('retainedCompoundOpenHarmonic')
                    event['retainedAccidental'] = spelling_export.printed_mark(
                        printed_accidentals, note_index, engraved_harmonic[0], prefixed_accidentals)
                    if note_index in mixed_fingers:
                        event['retainedReversedStoppedPair'] = note_index in reversed_stopped
                        event['retainedMixedHarmonicFingering'] = mixed_fingers[note_index]
                        if note_index in shared_stopped and third and note_index not in reversed_stopped:
                            event['retainedAccidental'] = 'natural'
                if type(owner) is int and 0 <= owner < len(source_notes):
                    event['retainedFollowingRest'] = source_notes[owner].get('followingRestBeats', 0)
                if is_grace:
                    event.update(
                        grace=True, graceOrdinal=placement['ordinal'], afterGrace=placement['after'],
                        graceSlash=placement['slash'], stealPercent=placement['steal'],
                        graceWrittenDuration=duration,
                        graceSourcePosition=source_notes[note_index].get('positionInMeasure'),
                        principalSourceIdentity=first_event + placement['principal'])
            rendered = self.events[first_event:]
            written_bars = self.bars[first_bar:]
            guitar_export.bind_links(rendered)
            self.string_continuations.extend(
                (dict(a, sourcePageIndex=page_index), dict(b, sourcePageIndex=page_index))
                for a, b in printed_string_export.continuations(page, rendered, written_bars))
            from . import technique_export, bow_position_export
            self.bow_position_directions.extend(
                dict(row, sourcePageIndex=page_index)
                for row in bow_position_export.plan(page, rendered, written_bars))
            instructions = technique_export.plan(page, rendered, written_bars, f'page:{page_index}')
            self.expressions.extend(instructions)
            instruction_columns = {(mark['startTick'], mark['staffIndex'], mark['staffCount'],
                                    mark['evidence'][0]['printedText']): mark for mark in instructions}
            from . import dynamic_export
            self.expressions.extend(dynamic_export.plan(
                page, rendered, written_bars, f'page:{page_index}',
                single_shared_direction=self.single_shared_direction))
            from . import hairpin_export
            self.expressions.extend(hairpin_export.plan(
                page, rendered, written_bars, f'page:{page_index}',
                single_shared_direction=self.single_shared_direction))
            for source, target, _ in straight_slide.bindings(page):
                # This global endpoint identity is an internal token, not a MusicXML number.
                token = first_event + target
                self.events[first_event+source]['slide_start'] = token
                self.events[first_event+target]['slide_stop'] = token
            from .performance import (
                _column_members, _rest_owned, _rest_span, _rest_identity, _resolve_pedal, _anchor, _resolve_rest_direction,
                _rest_column_span,
            )
            def absolute(anchor):
                if anchor is None:
                    return None
                m, q = anchor['measureIndex'], anchor['quarterBeatOffset']
                if not isinstance(m, int) or not 0 <= m <= len(page['measureBeats']):
                    raise ValueError('Expression anchor outside MusicXML page')
                if not isinstance(q, (int, float)) or not math.isfinite(q) or q < 0 or q > (page['measureBeats'][m] if m < len(page['measureBeats']) else 0):
                    raise ValueError('Expression anchor outside MusicXML measure')
                return offset+ticks(measure_starts[m]+q)
            from .arpeggio_notation import plan as arpeggio_plan
            from .neutral_rest_caption import is_caption, start as caption_start
            expression_marks = list(printed_pedal_direction.expand_paths(score.get('expressiveEvents', []), page))
            source_notes = score.get('notes', [])
            expression_owners, owner_counts = _printed_note_owners(expression_marks, source_notes)
            for group_mark, pair, members in parenthesized_note_group.retained(page):
                first, last = self.events[first_event + members[0]], self.events[first_event + members[-1]]
                number = next((n for n in range(1, 17) if parenthesis_level_ends[n] <= first['start']), None)
                if number is None:
                    continue
                parenthesis_level_ends[number] = last['end']
                group_id = parenthesized_note_group.group_id(group_mark, pair)
                lx, ly, rx, ry, lh, rh = pair.geometry
                first['retainedParenthesisStart'] = dict(id=group_id, number=number, x=lx, y=ly, height=lh)
                last['retainedParenthesisStop'] = dict(id=group_id, number=number, x=rx, y=ry, height=rh)
            for mark_index, supplied in enumerate(expression_marks):
                if (supplied.get('kind') == 'PARENTHESIZED_NOTE_GROUP'
                        or dynamic_export.compound_binding(supplied) is not None
                        or dynamic_export.floating_level_binding(supplied) is not None):
                    continue
                binding = _printed_note_binding(supplied)
                if binding is not None:
                    owner_index = expression_owners.get(mark_index)
                    if owner_index is None or owner_counts[binding[1], owner_index] != 1:
                        continue
                    _, retained_field = binding
                    if first_event + owner_index >= len(self.events):
                        continue
                    owner = self.events[first_event + owner_index]
                    note_identity = source_notes[owner_index]
                    if (owner.get('measureIndex') != note_identity.get('measureIndex')
                            or owner.get('staffIndex') != supplied.get('staffIndex')
                            or owner.get('staffCount') != supplied.get('staffCount')
                            or owner.get('sourceNoteIndex') != owner_index
                            or owner.get('durationFallback', False)):
                        continue
                    if supplied.get('scope') == 'NOTE':
                        start_anchor = supplied['start']
                        measure = owner['measureIndex']
                        quarter_beat = start_anchor['quarterBeatOffset']
                        if (measure >= len(page['measureBeats'])
                                or not 0 <= quarter_beat < page['measureBeats'][measure]):
                            continue
                        measure_start = measure_starts[measure]
                        expected = offset + ticks(measure_start + quarter_beat)
                        if (expected != owner['start']
                                or not offset + ticks(measure_start) <= owner['start']
                                < offset + ticks(measure_start + page['measureBeats'][measure])):
                            continue
                    owner[retained_field] = True
                    continue
                if supplied.get('kind') == 'ARPEGGIO':
                    for source_index in arpeggio_plan(supplied, page):
                        self.events[first_event+source_index]['retainedArpeggio'] = True
                    continue  # A source-owned note symbol, never a generic words direction.
                printed_pedal = printed_pedal_direction.read(supplied)
                if printed_pedal:
                    anchor = supplied['start']
                    start_tick = absolute(anchor)
                    bar_start = offset + ticks(measure_starts[anchor['measureIndex']])
                    if anchor['measureIndex'] == len(page['measureBeats']):
                        if printed_pedal['type'] != 'stop':
                            raise ValueError('Only a pedal stop can use the terminal boundary')
                        bar_start = offset + ticks(measure_starts[-2])
                    self.expressions.append(dict(supplied, identity=f"page:{page_index}/"+supplied['eventId'],
                                            startTick=start_tick, endTick=None, _printedPedal=printed_pedal,
                                            _pedalBarStart=bar_start))
                    continue
                mark = _resolve_pedal(dict(supplied), page, column_index)
                mark.pop('_printedPedal', None)
                mark.pop('_neutralRestCaption', None)
                string_caption = is_staff_technique(mark)
                if string_caption and (mark.get('targetEventId') or '').startswith('expression-rest-column:'):
                    identity = _rest_identity(mark, 'expression-rest-column:')
                    span = (_rest_column_span(page, *identity, .018, column_index)
                            if identity is not None and 0 <= identity[0] < len(page['measureBeats']) else None)
                    mark['start'], mark['end'] = (span[0] if span else None), None
                    mark['scope'] = 'PART' if span else 'UNRESOLVED'
                elif mark.get('eventId', '').startswith((_OMIT_SECOND + ':', _SECOND_ONLY + ':',
                                                          _BOTTOM_NOTE_SECOND_ONLY + ':')):
                    # The passage's bar anchor is only a search range. Reuse playback's
                    # source keys, but place the words once on the written attack clock.
                    isolated = dict(page, score=dict(score, expressiveEvents=[supplied]))
                    affected = _pass_exclusions(isolated, 0)
                    if not affected:
                        continue
                    proof = mark['evidence'][0]
                    if any(proof.get(key) != mark.get(key) for key in ('staffIndex', 'staffCount')):
                        continue
                    onset = min(self.events[first_event+i]['start'] for i, row in enumerate(page['events'])
                                if row.get('sourceNoteIndex') in affected)
                    mark.update(start=_anchor((onset-offset)/DIVISIONS, measure_starts), end=None, scope='PART')
                elif is_caption(mark):
                    mark['start'], mark['end'] = caption_start(mark, page), None
                    mark['scope'] = 'PART' if mark['start'] is not None else 'UNRESOLVED'
                    mark['_neutralRestCaption'] = mark['start'] is not None
                elif _rest_owned(mark):
                    span = _rest_span(mark, page, column_index)
                    mark['start'], mark['end'] = span if span else (None, None)
                    mark['scope'] = 'REST' if span else 'UNRESOLVED'
                    if span:
                        m, staff, count, position = _rest_identity(mark)
                        owned_full = [r for r in self.full_rests if r['sourcePageIndex'] == page_index
                                      and r['measureIndex'] == m and r['staffIndex'] == staff
                                      and r['staffCount'] == count and abs(r['positionInMeasure']-position) <= .018]
                        if len(owned_full) == 1:
                            mark['fullRestIdentity'] = owned_full[0]['restIdentity']
                _resolve_rest_direction(mark, page, column_index)
                if cue_caption.owns(mark):
                    mark['start'], mark['end'], mark['scope'] = None, None, 'UNRESOLVED'
                mark['_sourceSection'] = section
                mark['identity'] = f'page:{page_index}/'+mark['eventId']
                members = _column_members(mark, page, column_index)
                mark['ownerIds'] = [first_event+i for i in members]
                owned = [self.events[first_event+i] for i in members]
                exact_column = owned and all(
                    not n.get('durationFallback', False) and n['start'] == owned[0]['start']
                    and (mark['kind'] == 'TEMPO_MARKING' or string_caption
                         or owns_chord(mark)
                         or n['end'] == owned[0]['end']) for n in owned)
                if exact_column and mark['kind'] == 'FERMATA':
                    # A pickup can shorten the decoded measure after the cached
                    # fermata coordinates were calculated. The proved head owns both edges.
                    mark['startTick'], mark['endTick'] = owned[0]['start'], owned[0]['end']
                    self.expressions.append(mark)
                    continue
                if exact_column:
                    # A proved physical column supplies the actual attack/release even when
                    # a cached pre-pickup anchor used the nominal measure duration.
                    mark['startTick'] = owned[0]['end'] if mark['kind'] in ('BREATH', 'CAESURA') else owned[0]['start']
                    mark['endTick'] = None if mark['kind'] in GRADUAL else absolute(mark.get('end'))
                    if string_caption or cue_caption.owns(mark):
                        mark['scope'] = 'PART'
                    local_starts = [0]
                    for duration in page['measureBeats']:
                        local_starts.append(local_starts[-1] + duration)
                    resolved_start = _anchor((mark['startTick'] - offset) / DIVISIONS, local_starts)
                    if mark['kind'] in GRADUAL:
                        mark['endTick'] = absolute(preserve_end(mark, resolved_start, page))
                else:
                    mark['startTick'], mark['endTick'] = absolute(mark.get('start')), absolute(mark.get('end'))
                    if mark.get('scope') == 'UNRESOLVED':
                        mark['startTick'] = None
                if mark['startTick'] is not None:
                    duplicate_instruction = mark['kind'] == 'UNRESOLVED_DIRECTION' and any(
                        row.get('sourceId') == 'printed-expression-word'
                        and (mark['startTick'], mark['staffIndex'], mark['staffCount'], row.get('printedText'))
                        in instruction_columns for row in mark.get('evidence', []))
                    if not duplicate_instruction:
                        self.expressions.append(mark)
                    elif string_caption and mark.get('qualifierText') == 'staff-text-below':
                        key = (mark['startTick'], mark['staffIndex'], mark['staffCount'],
                               mark['evidence'][0]['printedText'])
                        instruction_columns[key]['qualifierText'] = 'printed-word-below'
            for mark in self.expressions[first_expression:]:
                mark['sourcePageIndex'] = page_index
            offset += local_start
        if not self.bars:
            raise ValueError('No interpreted measures to export')

    def _collect_beams(self, page, source_notes, first_bar):
        """Bind page groups before translating their event indices to score indices."""
        beam = page['score'].get('beamSource')
        groups = []
        if beam:
            beam = checked_beams(beam, len(source_notes))
            groups = beam_export.bind(beam, page['events'])
            first_event = len(self.events)
            for identities, bridges, hooks in groups:
                columns = [tuple(first_event + index for index in col) for col in identities]
                self.printed_beams.append((columns, bridges, hooks))
            staff_runs = beam_export.physical_beam_runs(groups, beam['groups'], page['events'])
            groups = [group for group, _ in staff_runs]
            for (identities, bridges, hooks), tuplet_mark in staff_runs:
                columns = [tuple(first_event + index for index in col) for col in identities]
                self.staff_beam_runs.append((columns, bridges, hooks))
                leading_sixteenths = len(columns) == 4 and bridges == [3, 1, 1]
                if not all(columns) or not (leading_sixteenths or len(columns) == 3 and bridges == [1, 1]):
                    continue
                pattern = []
                for col in identities:
                    members = [source_notes[page['events'][index]['sourceNoteIndex']] for index in col]
                    if any(n.get('tupletDivisor') != 3 or n.get('tupletNormalNotes') != 2 for n in members):
                        break
                    figures = {(n.get('beamCount'), n.get('augmentationDots')) for n in members}
                    if len(figures) != 1:
                        break
                    pattern.append(figures.pop())
                dotted = pattern == [(1, 1), (2, 0), (1, 0)]
                if (leading_sixteenths and pattern == [(2, 0), (2, 0), (1, 0), (1, 0)]
                        or not leading_sixteenths and (pattern in ([(1, 0), (2, 0), (1, 0)], [(1, 0)] * 3)
                                                      or dotted and tuplet_mark is not None)):
                    self.printed_triplets.append((columns, pattern, first_bar, len(page['measureBeats']),
                                             tuplet_mark))
        return groups

    def _written_clocks(self, page, source_notes, written, offset, local_start):
        """Extend a final bar only for a note proved to own that terminal span."""
        nominal_end = local_start
        last_measure = len(page['measureBeats']) - 1
        last_measure_start = self.bars[-1]['start'] - offset if last_measure >= 0 else 0
        written_clocks = []
        for note_index, note in enumerate(page['events']):
            placement = written.get(note_index)
            if placement is None:
                start, duration, is_grace = ticks(note['startBeat']), ticks(note['durationBeats']), False
            else:
                start, duration, is_grace = placement['start'], placement['duration'], placement['grace']
            end = start if is_grace else start + duration
            if end > nominal_end + 2:
                if not owns_terminal_span(note, source_notes, last_measure, last_measure_start, start, end):
                    raise ValueError('MusicXML note duration lies outside the page timeline')
                local_start = max(local_start, end)
            if duration <= 0:
                raise ValueError('MusicXML note duration lies outside the page timeline')
            written_clocks.append((start, duration, is_grace))
        if local_start != nominal_end:
            self.bars[-1]['length'] = local_start - last_measure_start
        return written_clocks, local_start

    def plan_parts(self):
        """Join printed continuations and index the resulting written bars."""
        from .hairpin_continuation import join_written
        join_written(self.document['pages'], self.expressions,
                     tuple(i in self.accompaniment for i in range(len(self.document['pages']))) if self.accompaniment else ())
        navigation_export.document_endings(self.document['pages'], self.bars, self.continuations)
        self.physical_bars = self.bars
        self.physical_to_output = list(range(len(self.bars)))
        if self.continuations:
            self.bars, self.physical_to_output = _join_printed_measures(
                self.bars, self.continuations, self.full_rests, self.printed_rest_groups)
        from .sudden_dynamic import combine as combine_sudden_dynamics
        self.expressions = combine_sudden_dynamics(self.expressions)
        if self.single_shared_direction:
            # Dashes share a sequence. Number wedges per lane until the physical join.
            _number_directions(sorted(self.expressions, key=lambda m: (m['startTick'], m.get('staffIndex', 0))))
        self.root = ET.Element('score-partwise', version='4.0')
        element(element(self.root, 'work'), 'work-title', self.document.get('inputName', 'Interpreted score'))
        identification = element(self.root, 'identification')
        element(element(identification, 'encoding'), 'software', 'Sheet Music Recognition')
        misc = element(identification, 'miscellaneous')
        element(misc, 'miscellaneous-field', 'Concert-pitch reconstruction; recognition and estimated timing require review.', name='interpretation')
        self.part_list = element(self.root, 'part-list')
        self.beam_continuations = {i for columns, _, _ in self.staff_beam_runs for column in columns[1:] for i in column}
        self.beamed_owners = {owner for columns, _, _ in self.printed_beams for column in columns for owner in column}
        self.crossed_heads = set()
        self.rendered_beam_columns = {}
        self.opposed_stems = []
        self.bar_starts = [bar['start'] for bar in self.bars]
        self.bar_ends = [bar['start'] + bar['length'] for bar in self.bars]
        self.bar_indexes = {bar['start']: self.physical_to_output[index]
                       for index, bar in enumerate(self.physical_bars)}
        self._plan_staffs()

    def direction_bar(self, tick, allow_final=False):
        index = bisect_right(self.bar_starts, tick) - 1
        if index >= 0 and (tick < self.bar_ends[index] or allow_final and tick == self.bar_ends[-1]):
            return index
        return None

    def written_direction_bar(self, start, tick):
        index = self.bar_indexes.get(start)
        if index is not None and start <= tick <= self.bar_ends[index]:
            return index
        return None

    def _plan_staffs(self):
        if self.full_rests:
            self.staffs = sorted({self.physical_staff(n) for n in self.events}
                            | {self.physical_staff(r) for r in self.full_rests}
                            | {self.physical_staff(m) for m in self.expressions if m.get('scope') == 'REST'})
        else:
            # Preserve the existing literal-only reconstruction and part identities.
            self.staffs = sorted({self.physical_staff(n)[0] for n in self.events}
                            | {self.physical_staff(m)[0] for m in self.expressions if m.get('scope') == 'REST'}) or [0]
        # Consumers assign staff numbers by part order, even if the first ID is P2.
        # Preserve printed positions through silent lanes in a stable staff layout.
        # Mixed layouts lack a unique correspondence between their part numbers.
        self.silent_staffs = set()
        counts = {n.get('staffCount') for n in self.events}
        if self.braced_accompaniment:
            # The printed systems prove the entire roster, even when no notes
            # or measure rests survived on one lane of the continuing pair.
            required = {(i, 3) if self.full_rests else i for i in range(3)}
            self.silent_staffs = required.difference(self.staffs)
            self.staffs = sorted(required.union(self.staffs))
        elif self.entering and counts == {3}:
            # No four-staff system survived the selection. Its upper lane remains
            # silent so playback, part order and the retained names still agree.
            required = {(i, 4) if self.full_rests else i for i in range(4)}
            self.silent_staffs = required.difference(self.staffs)
            self.staffs = sorted(required.union(self.staffs))
        elif len(counts) == 1:
            count = next(iter(counts))
            if (type(count) is int and 2 <= count <= 32
                    and (not self.full_rests or all(size == count for _, size in self.staffs))):
                last = max(n.get('staffIndex', 0) for n in self.events)
                if 0 < last < count:
                    required = {(i, count) if self.full_rests else i for i in range(last)}
                    self.silent_staffs = required.difference(self.staffs)
                    self.staffs = sorted(required.union(self.staffs))
        self.crossed = {(n['staffIndex'], n['start'], n['end']) for n in self.events if n.get('crossedSixteenth')}
        self.open_harmonic_measures = []
        self.octave_staff_spans = {}
        label_expressions = self.expressions
        if self.accompaniment:
            label_expressions = [
                dict(mark, staffIndex=self.physical_staff(mark)[0], staffCount=3)
                if mark.get('sourcePageIndex') in self.accompaniment else mark
                for mark in self.expressions]
        self.labels = opening_labels(label_expressions, self.roster) if not self.entering else {
            ((staff, 4) if self.full_rests else staff): text for staff, text in self.entering.items()
        }
        if self.braced_accompaniment and self.accompaniment and self.roster and not self.labels:
            from .printed_staff_labels import entrance_caption
            caption = entrance_caption(self.roster[0])
            if caption:
                self.labels[(0, 3) if self.full_rests else 0] = caption

    def _assign_voices(self, notes, staff, printed_rests):
        """Allocate tied attacks, tremolo pairs and beam groups before emitting notes."""
        tie_links = _part_tie_links(notes, staff)
        tie_sources = {}
        for current, earlier in tie_links.items():
            prior, n = notes[earlier], notes[current]
            tie_sources[n['sourceIdentity']] = prior
            prior['tie_start'] = True
            n['tie_stop'] = True
            self.retained_slur_ties.add((prior['sourceIdentity'], n['sourceIdentity']))
        ornament_export.bind_trill_waves(notes, tie_links)
        tied_order = tied_eighth_voices(notes, tie_links, self.bar_ends)
        tied_order.update(opposed_tie_origins(notes, tie_links, self.beamed_owners))
        groups = defaultdict(list)
        for n in notes:
            if not n.get('grace', False):
                octave = 0 if event_kind(n) == 'UNPITCHED' else n.get('octaveShift', 0)
                side = tied_order.get(n['sourceIdentity'], n['retainedPrintedVoiceSide'])
                pair = n.get('retainedTremolo')
                owner = (n['tremoloPage'], pair['pair']) if pair else ()
                groups[n['start'], n['end'], octave, side, n['parallelLowerRest'], owner].append(n)
        triplet_links, triplet_owners = rest_led_continuations(notes, printed_rests, self.bar_ends)
        opposed = beam_export.opposed_attacks(groups, self.beamed_owners, self.bar_starts)
        opposed.update(complete_stem_order(groups, self.beamed_owners, self.bar_starts, self.bar_ends, tie_sources))
        new_attacks = ({n['start'] for n in notes if not n.get('grace') and not n['tie_stop']}
                       if tie_sources else set())
        voice_ends = []
        # Reserve the same voice across both endpoints, even if another
        # attack starts at the release of the first half of the pair.
        releases = {key[-1]: key[1] for key, chord in groups.items()
                    if key[-1] and chord[0]['retainedTremolo']['type'] == 'stop'}
        pair_voices = {}
        # For two complete lines, reserve the upstem voice first even when
        # its chord sustains over shorter downstem notes.
        def allocation_order(item):
            key, chord = item
            return key[0], chord[0].get('accompanimentSide') or opposed.get(chord[0]['sourceIdentity'], chord[0]['sharedVoiceOrder']), key

        for (start, end, *_, pair), chord in sorted(groups.items(), key=allocation_order):
            if pair:
                if chord[0]['retainedTremolo']['type'] == 'stop':
                    for n in chord:
                        n['voice'] = pair_voices[pair]
                    continue
                end = releases[pair]
            voice = next((i for i, at in enumerate(voice_ends) if at <= start), len(voice_ends))
            side = chord[0].get('accompanimentSide')
            if side:
                preferred = int(side > 0)
                if preferred == 1 and not voice_ends:
                    voice_ends.append(start)
                if preferred == len(voice_ends) or voice_ends[preferred] <= start:
                    voice = preferred
            prior = triplet_links.get(start)
            if (prior and end - start == DIVISIONS // 6
                    and all(n['retainedStemDirection'] == 1 and n.get('tupletActualNotes') == 3 for n in chord)
                    and voice_ends[prior['voice'] - 1] <= start):
                voice = prior['voice'] - 1
            # A continuation can reuse its releasing voice only if there is
            # no fresh attack to displace or printed beam already in progress.
            if (tie_sources and not pair and start not in new_attacks
                    and all(n['sourceIdentity'] in tie_sources
                            and n['sourceIdentity'] not in self.beam_continuations for n in chord)):
                lanes = {tie_sources[n['sourceIdentity']].get('voice') for n in chord}
                if len(lanes) == 1:
                    lane = lanes.pop()
                    if lane is not None and voice_ends[lane - 1] <= start:
                        voice = lane - 1
            if voice == len(voice_ends):
                voice_ends.append(end)
            else:
                voice_ends[voice] = end
            if pair:
                pair_voices[pair] = voice + 1
            for n in chord:
                n['voice'] = voice + 1
        beam_export.retain_voices(self.staff_beam_runs, groups, self.bar_starts, self.bar_ends)
        return voice_ends, triplet_owners

    def _mixed_triplets(self, by_source):
        mixed_edges = {}
        mixed_bars = set()
        for columns, pattern, first_bar, page_bar_count, tuplet_mark in self.printed_triplets:
            if any(owner not in by_source for column in columns for owner in column):
                continue
            members = [[by_source[owner] for owner in column] for column in columns]
            first = members[0][0]
            key = first['voice'], first['measureIndex']
            if type(key[1]) is not int or not 0 <= key[1] < page_bar_count:
                continue
            physical_bar_index = first_bar + key[1]
            bar = self.physical_bars[physical_bar_index]
            bar_index = self.physical_to_output[physical_bar_index]
            cursor = first['start']
            if not bar['start'] <= cursor < bar['start'] + bar['length']:
                continue
            edges = {}
            for i, (col, (level, dots)) in enumerate(zip(members, pattern, strict=True)):
                edge = 'start' if i == 0 else 'stop' if i == len(members) - 1 else None
                duration = DIVISIONS // (3 if level == 1 else 6)
                if dots:
                    duration += duration // 2
                end = cursor + duration
                if any((n['voice'], n['measureIndex']) != key or n['start'] != cursor
                       or n['end'] != end or n.get('grace', False)
                       or n.get('tupletActualNotes') != 3 or n.get('tupletNormalNotes') != 2
                       for n in col):
                    break
                if edge:
                    edges[key[0], cursor, end] = edge, tuplet_mark
                cursor = end
            else:
                if cursor <= bar['start'] + bar['length']:
                    mixed_edges.update(edges)
                    if pattern == [(1, 0), (2, 0), (1, 0)]:
                        mixed_bars.add((key[0], bar_index))
        return mixed_edges, mixed_bars

    def write_part(self, identity, bpm):
        """Emit one staff, keeping measure-local clocks separate for each voice."""
        from . import bow_position_export, slur_export
        from .printed_tempo_spans import TEMPO

        staff, count = identity if self.full_rests else (identity, None)
        def same_staff(row):
            lane = self.physical_staff(row)
            return lane == identity if self.full_rests else lane[0] == staff

        ambiguous_index = bool(self.full_rests) and sum(key[0] == staff for key in self.staffs) > 1
        part_id = f'P{staff+1}C{count}' if ambiguous_index else f'P{staff+1}'
        name = f'Staff {staff+1} of {count}' if ambiguous_index else f'Staff {staff+1}'
        label = self.labels.get((staff, count) if self.full_rests else staff, name)
        element(element(self.part_list, 'score-part', id=part_id), 'part-name', label)
        part = element(self.root, 'part', id=part_id)
        notes = sorted((n for n in self.events if same_staff(n)), key=lambda n: (n['start'], notation_order(n)))
        staff_spans = [(self.physical_to_output[first], self.physical_to_output[last], shift, bounds)
                       for first, last, owner, staff_count, shift, bounds in self.printed_octaves
                       if same_staff({'staffIndex': owner, 'staffCount': staff_count,
                                       'sourcePageIndex': self.physical_bars[first]['sourcePageIndex']})]
        clef_changes = clef_export.plan(notes)
        emitted_clefs = set()
        silent = [r for r in self.full_rests if same_staff(r)]
        rests_by_bar = defaultdict(list)
        for row in silent:
            rests_by_bar[row['barIndex']].append(row)
        rest_groups_by_bar = defaultdict(list)
        for group in self.printed_rest_groups:
            if same_staff(group):
                rest_groups_by_bar[group['firstBar']].append(group)
        printed_rests = [(row['start'], row['end']) for row in self.literal_rests if same_staff(row)]
        literal_edges = {tick for rest in printed_rests for tick in rest}
        display_rests = {(r['start'], r['end']): r['restDisplay'] for r in self.literal_rests
                         if same_staff(r) and 'restDisplay' in r}
        _bind_glissandos(notes)
        def belongs(mark):
            if owns_staff_label(mark) or printed_tab_export.owns(mark):
                return False
            if owns_chord(mark):
                if mark.get('sourcePageIndex') in self.accompaniment:
                    return same_staff(dict(mark, staffIndex=0))
                return staff == 0 and (not self.full_rests or count == mark.get('staffCount'))
            # The dance instruction applies to the score but is printed once above the system.
            if mark['kind'] == 'UNRESOLVED_DIRECTION' and mark.get('eventId', '').startswith('printed-dance-tempo:'):
                return same_staff(mark)
            # A single printed tempo caption affects the full score, but the
            # independent-part projection must not print a copy on every staff.
            if (mark.get('scope') == 'SCORE' and mark['kind'] in TEMPO
                    and any(e.get('sourceId') == 'printed-expression-word'
                            and e.get('printedText', '').strip() for e in mark.get('evidence', ()))):
                return identity == self.staffs[0]
            return mark.get('scope') == 'SCORE' or same_staff(mark)

        marks = sorted((m for m in self.expressions if belongs(m)),
                       key=lambda m: (m['startTick'], not _pedal_stop(m)))
        marks = list(_written_pedal_marks(marks))
        if not self.single_shared_direction:
            _number_directions(marks)
        rendered, rest_symbols = set(), []
        for mark in marks:
            if mark['kind'] not in ('FERMATA', 'BREATH', 'CAESURA'):
                continue
            release = mark['endTick'] if mark['kind'] == 'FERMATA' else mark['startTick']
            if release is None:
                continue
            symbol = dict(kind=mark['kind'], start=mark['startTick'], release=release,
                          value='tick' if 'tick' in mark.get('qualifierText', '') else 'comma',
                          inverted=mark.get('qualifierText') == 'fermata inverted')
            if mark.get('scope') == 'REST' and mark['kind'] == 'FERMATA':
                owned = [r for r in silent if r['restIdentity'] == mark.get('fullRestIdentity')]
                if owned:
                    owned[0]['releaseSymbols'].append(symbol)
                    rendered.add(mark['identity'])
                elif release > mark['startTick'] and not any(n['start'] < release and n['end'] > mark['startTick'] for n in notes):
                    rest_symbols.append(symbol)
                    rendered.add(mark['identity'])
                continue
            eligible = [n for n in notes if not n.get('grace', False) and n['end'] == release and not n.get('durationFallback', False)
                        and (not mark['ownerIds'] or n['sourceIdentity'] in mark['ownerIds'])]
            if eligible:
                selected = (min if symbol['inverted'] else max)(eligible, key=(
                    (lambda n: display_position(n)) if any(event_kind(n) == 'UNPITCHED' for n in eligible)
                    else (lambda n: n['midi'])))
                selected.setdefault('releaseSymbols', []).append(symbol)
                rendered.add(mark['identity'])
        directions_by_bar = defaultdict(list)
        string_lines_by_bar = defaultdict(list)
        occupied_brackets = defaultdict(list)
        bow_starts = {}
        for mark in sorted(self.bow_position_directions, key=lambda row: row['start']):
            if not same_staff(mark) or 'connector' not in mark:
                continue
            key = mark['barStart'], mark['staffIndex'], mark['staffCount'], mark['lineNumber']
            if mark['connector'] == 'start':
                bow_starts[key] = mark['start']
            else:
                occupied_brackets[int(mark['lineNumber'])].append((bow_starts.pop(key), mark['start']))
        for first, stop in sorted(self.string_continuations, key=lambda pair: pair[0]['start']):
            if not same_staff(first):
                continue
            number = next((n for n in range(1, 17) if all(
                end < first['start'] or start > stop['start'] for start, end in occupied_brackets[n])), None)
            if number is None:
                raise ValueError('Too many overlapping printed string continuations')
            indexes = [self.written_direction_bar(row['barStart'], row['start']) for row in (first,stop)]
            if None in indexes:
                raise ValueError('Unresolved printed string continuation in MusicXML')
            occupied_brackets[number].append((first['start'], stop['start']))
            for index, row in zip(indexes, (first,stop)):
                string_lines_by_bar[index].append(dict(row, lineNumber=str(number)))
        bow_positions_by_bar = defaultdict(list)
        for mark in self.bow_position_directions:
            if same_staff(mark):
                index = self.written_direction_bar(mark['barStart'], mark['start'])
                if index is not None:
                    bow_positions_by_bar[index].append(mark)
        for mark in marks:
            if mark['identity'] not in rendered:
                tick = mark['startTick']
                if mark.get('_printedPedal'):
                    index = self.written_direction_bar(mark['_pedalBarStart'], tick)
                elif mark.get('_hairpin') or mark.get('_lexicalHairpin'):
                    index = self.written_direction_bar(mark['_hairpinStartBarStart'], tick)
                elif mark.get('_absoluteDynamic'):
                    index = self.written_direction_bar(mark['_absoluteDynamicBarStart'], tick)
                elif mark.get('_playingInstruction'):
                    # A terminal after-grace belongs to its original written bar.
                    index = self.written_direction_bar(mark['_playingInstructionBarStart'], tick)
                else:
                    index = self.direction_bar(tick, allow_final=_pedal_stop(mark))
                if index is not None:
                    directions_by_bar[index].append(('start', mark))
            if mark.get('_hairpin'):
                index = self.written_direction_bar(mark['_hairpinEndBarStart'], mark['endTick'])
                if index is not None:
                    directions_by_bar[index].append(('wedge', mark))
            if '_dashNumber' in mark:
                index = self.direction_bar(mark['endTick'], allow_final=True)
                if index is not None:
                    directions_by_bar[index].append(('dashes', mark))
        voice_ends, triplet_owners = self._assign_voices(notes, staff, printed_rests)
        by_source = {n['sourceIdentity']: n for n in notes}
        mixed_edges, mixed_bars = self._mixed_triplets(by_source)

        grace_groups = defaultdict(list)
        for n in notes:
            if n.get('grace', False):
                owner = by_source.get(n['principalSourceIdentity'])
                if owner is None or owner.get('grace', False):
                    raise ValueError('Grace principal is outside exported part')
                n['voice'] = owner['voice']
                grace_groups[n['principalSourceIdentity'], n['afterGrace']].append(n)
        del by_source

        def emit_graces(measure, bar_index, chord, after, anchor, flats):
            pending = [attack for n in chord if anchor == (n['end'] if after else n['start'])
                       for attack in grace_export.attacks(grace_groups.get((n['sourceIdentity'], after), ()))]
            pending.sort(key=lambda attack: (attack[0]['graceOrdinal'], attack[0]['sourceIdentity']))
            for position, attack in enumerate(pending):
                lead = attack[0]
                lead_grace = lead
                if len(attack) > 1:
                    lead_grace = dict(lead, stealPercent=math.fsum(g['stealPercent'] for g in attack))
                source_stem = _chord_stem(attack)
                for member, g in enumerate(attack):
                    emitted = emit_note(measure, g['graceWrittenDuration'], g['voice'], g, flats=flats,
                                        chord=member > 0, source_stem=source_stem,
                                        articulation_flags=g['retainedArticulations'],
                                        grace=g if member else lead_grace, bow_direction=g.get('retainedBow'))
                    self.octave_owned[emitted] = 0 if event_kind(g) == 'UNPITCHED' else g.get('octaveShift', 0)
                    if g['hasSourceAccidental']:
                        self.accidental_source_marks.add(emitted)
                    owner = g['sourceIdentity']
                    if owner in self.requested_slur_owners:
                        self.slur_attacks[owner] = emitted
                    if not member and owner in self.beamed_owners:
                        owners = frozenset(head['sourceIdentity'] for head in attack)
                        self.rendered_beam_columns[owners] = beam_export.WrittenColumn(
                            emitted, part_id, bar_index, lead['voice'], anchor, anchor,
                            (lead['principalSourceIdentity'], after, position))
        sounding = [n for n in notes if not n.get('grace', False)]
        next_note = 0
        present = []
        for index, bar in enumerate(self.bars):
            measure = element(part, 'measure', number=self.first_number+index)
            self.octave_measure_pages[measure] = bar['sourcePageIndex']
            if bar['octaveReturn']:
                self.octave_system_starts.add(measure)
            if 'writtenOpenHarmonics' in bar and same_staff({'staffIndex': 0, 'staffCount': 1}):
                self.open_harmonic_measures.append((measure, bar['writtenOpenHarmonics']))
            attributes = element(measure, 'attributes')
            element(attributes, 'divisions', DIVISIONS)
            element(element(attributes, 'key'), 'fifths', bar['key'])
            time = element(attributes, 'time')
            if bar.get('timeSymbol'):
                time.set('symbol', bar['timeSymbol'])
            numerator, denominator = bar['meter']
            if ticks(numerator*4/denominator) != bar['length']:
                # Retain actual timeline for pickups or unusual inferred bars.
                measure.set('implicit', 'yes')
            element(time, 'beats', numerator)
            element(time, 'beat-type', denominator)
            if bar['start'] in clef_changes:
                clef_export.write(attributes, clef_changes[bar['start']])
                emitted_clefs.add(bar['start'])
            for group in rest_groups_by_bar.get(index, ()):
                element(element(attributes, 'measure-style'), 'multiple-rest', group['measureCount'])
            if bar['leftRepeat'] or bar['endingStart']:
                left = element(measure, 'barline', location='left')
                if bar['leftRepeat']:
                    element(left, 'bar-style', 'heavy-light')
                if bar['endingStart']:
                    number, label = bar['endingStart']
                    element(left, 'ending', label, number=number, type='start')
                if bar['leftRepeat']:
                    element(left, 'repeat', direction='forward')
            if not self.single_shared_direction or staff == 0:
                navigation_export.write(measure, bar)
            tempos = list(bar['tempos'])
            bar_directions = directions_by_bar.get(index, ())
            opening_tempo_word = None
            if (index == 0 or bar['resetTempo']) and not any(
                    _tempo_tick(t, bar) == 0 for t in tempos):
                opening_tempo_word = next((mark for action, mark in bar_directions
                    if action == 'start' and mark['kind'] == 'TEMPO_MARKING'
                    and mark['startTick'] == bar['start'] and any(
                        e['sourceId'] == 'printed-expression-word' and e.get('printedText', '').strip()
                        for e in mark.get('evidence', ()))), None)
                if opening_tempo_word is None and (not self.single_shared_direction or staff == 0):
                    # A playback default or page reset is not a printed tempo mark.
                    element(measure, 'sound', tempo=str(bpm))
            for tempo in tempos:
                unit, dots, marked_bpm = tempo_mark(tempo)
                direction = element(measure, 'direction', placement='above')
                metronome = element(element(direction, 'direction-type'), 'metronome')
                element(metronome, 'beat-unit', unit)
                for _ in range(dots):
                    element(metronome, 'beat-unit-dot')
                element(metronome, 'per-minute', format(Decimal(str(marked_bpm)).normalize(), 'f'))
                element(direction, 'offset', _tempo_tick(tempo, bar), sound='yes')
                element(direction, 'sound', tempo=str(tempo['bpm']))
            a, b = bar['start'], bar['start']+bar['length']
            for continuation in string_lines_by_bar.get(index, ()):
                printed_string_export.write_continuation(measure, continuation, continuation['start'] - a)
            for bow_position in bow_positions_by_bar.get(index, ()):
                bow_position_export.write(measure, bow_position, bow_position['start'] - a)
            for action, mark in bar_directions:
                if self.single_shared_direction and staff != 0 and mark.get('scope') == 'SCORE':
                    continue
                if action == 'start':
                    expression_direction(measure, mark, mark['startTick']-a,
                                         playback_bpm=bpm if mark is opening_tempo_word else None)
                    if '_dashNumber' in mark:
                        dash = element(measure, 'direction', placement='above')
                        element(element(dash, 'direction-type'), 'dashes', type='start', number=mark['_dashNumber'])
                        element(dash, 'offset', mark['startTick']-a)
                elif action == 'wedge':
                    stop = element(measure, 'direction', placement='below')
                    tip = {'niente': 'yes'} if mark.get('_niente') and mark['_hairpin'] == 'diminuendo' else {}
                    element(element(stop, 'direction-type'), 'wedge', type='stop',
                            number=mark['_hairpinNumber'], **mark.get('_hairpinGeometry', {}), **tip)
                    element(stop, 'offset', mark['endTick']-a)
                else:
                    dash = element(measure, 'direction', placement='above')
                    element(element(dash, 'direction-type'), 'dashes', type='stop', number=mark['_dashNumber'])
                    element(dash, 'offset', mark['endTick']-a)
            # Carry sustained notes forward and consume each onset in score order.
            present = [n for n in present if n['end'] > a]
            while next_note < len(sounding) and sounding[next_note]['start'] < b:
                n = sounding[next_note]
                next_note += 1
                if n['end'] > a:
                    present.append(n)
            bar_rests = rests_by_bar.get(index, ())
            voices = sorted({n['voice'] for n in present}) or ([] if bar_rests else [1])
            primary_voice = voices[0] if voices else None
            sounding_intervals = [(n['start'], n['end']) for n in present] if len(voices) > 1 else ()
            bar_printed_rests = [span for span in printed_rests if a <= span[0] and span[1] <= b]
            gap_edges = literal_edges
            if not bar_printed_rests and bar.get('restColumns') and not bar_rests:
                source = self.document['pages'][bar['sourcePageIndex']]['score'].get('notes', [])
                bar_printed_rests = paired_rest_spans(bar['restColumns'], present, source, a, b)
                if bar_printed_rests:
                    gap_edges = {t for span in bar_printed_rests for t in span}
            # A staff change in the accompaniment opens a longer gap. The short
            # printed rests still belong to the continuing triplet voice.
            rest_owners = {span: triplet_owners[span]['voice'] for span in bar_printed_rests
                           if span in triplet_owners}
            claimed_rests = set()
            rest_voices = {max(1000, len(voice_ends))+i+1: row for i, row in enumerate(bar_rests)}
            if not bar_printed_rests and not any(a < at < b for at in clef_changes):
                voices = slur_export.voice_emission_order(voices, present, a, self.confirmed_slurs_by_start)
            voices.extend(rest_voices)
            for vi, voice in enumerate(voices):
                if vi:
                    element(element(measure, 'backup'), 'duration', bar['length'])
                if identity in self.silent_staffs and not bar_printed_rests:
                    emit_note(measure, bar['length'], voice, fragment_end=b, full_measure=True)
                    continue
                if voice in rest_voices:
                    row = rest_voices[voice]
                    emit_note(measure, bar['length'], voice, fragment_end=b,
                              rest_symbols=row['releaseSymbols'], full_measure=True)
                    continue
                gap_options = dict(sounding=sounding_intervals, primary=voice == primary_voice,
                                   crossed=self.crossed if not bar_printed_rests and any(
                                       n.get('crossedSixteenth') for n in present) else (),
                                   staff=staff, bar=(a, b), parallel_whole=bool(bar_rests),
                                   printed_rests=[r for r in bar_printed_rests
                                                  if rest_owners.get(r, voice) == voice],
                                   claimed_rests=claimed_rests,
                                   display_rests=display_rests)
                first_voice_element = len(measure)
                eligible_tuplets = set()
                cursor = a
                segments = defaultdict(list)
                for n in present:
                    if n['voice'] == voice:
                        segments[max(a,n['start']),min(b,n['end'])].append(n)
                ordered = sorted(segments.items())
                nested = nested_sextuplets(ordered, literal_edges)
                nested_releases = {end for _, end in nested.values()}
                pair_edges = {}
                for i, ((start, end), chord) in enumerate(ordered[:-1]):
                    if (start, end) in pair_edges:
                        continue
                    (next_start, next_end), following = ordered[i + 1]
                    if (end != next_start or end - start != DIVISIONS // 2
                            or next_end - next_start != end - start):
                        continue
                    if all(n['start'] == onset and n['end'] == release
                           and n.get('tupletActualNotes', 1) == n.get('tupletNormalNotes', 1) == 2
                           for onset, release, heads in ((start, end, chord),
                                                         (next_start, next_end, following))
                           for n in heads):
                        pair_edges[start, end] = 'start'
                        pair_edges[next_start, next_end] = 'stop'
                for (start, end), chord in ordered:
                    printed_rest_start = None
                    if start in nested:
                        rest, _ = nested[start]
                        if cursor != rest:
                            raise ValueError('Nested tuplet rest overlaps another event')
                        printed_rest = emit_note(measure, start - rest, voice, fragment_end=start,
                                                 rest_symbols=rest_symbols)
                        nested_tuplet_mark(printed_rest, 1, 'start', (3, 2), 'eighth')
                    elif start > cursor:
                        if start - cursor == 2 * DIVISIONS and any(n['parallelLowerRest'] for n in chord):
                            emit_note(measure, start - cursor, voice, fragment_end=start, rest_symbols=rest_symbols)
                        else:
                            # A padding rest or a split gap must never reconnect a beam.
                            before = len(measure)
                            literal = ((cursor, start) in gap_options['printed_rests']
                                       and (cursor, start) not in claimed_rests)
                            emit_rest_gap(measure, cursor, start, voice, rest_symbols, gap_edges, **gap_options)
                            if (literal and len(measure) == before + 1 and measure[-1].tag == 'note'
                                    and measure[-1].find('rest') is not None and measure[-1].get('print-object') != 'no'
                                    and measure[-1].findtext('type') in ('eighth', '16th')):
                                printed_rest_start = cursor
                    fragment_start = start
                    source_stem = _chord_stem(chord)
                    for duration in duration_parts(end-start, chord):
                        fragment_end = fragment_start + duration
                        if any(fragment_start == n['start'] for n in chord) and start in clef_changes and start not in emitted_clefs:
                            clef_export.write(element(measure, 'attributes'), clef_changes[start])
                            emitted_clefs.add(start)
                        emit_graces(measure, index, chord, False, fragment_start, bar['key']<0)
                        articulation_flags = articulation_export.chord_marks(chord, fragment_start)
                        bow_directions = bow_export.chord_marks(chord, fragment_start)
                        for ci, n in enumerate(chord):
                            emitted = emit_note(measure, duration, voice, n, chord=ci>0, source_stem=source_stem,
                                      stop=fragment_start > n['start'] or n['tie_stop'],
                                      start=fragment_end < n['end'] or n['tie_start'], flats=bar['key']<0,
                                      gliss_start=fragment_end==n['end'] and 'gliss_start' in n,
                                      gliss_stop=fragment_start==n['start'] and 'gliss_stop' in n,
                                      slide_start=fragment_end==n['end'] and 'slide_start' in n,
                                      slide_stop=fragment_start==n['start'] and 'slide_stop' in n,
                                      fragment_end=fragment_end, articulation_flags=articulation_flags[ci],
                                      attack_fragment=fragment_start==n['start'], bow_direction=bow_directions[ci])
                            if ci == 0:
                                column_head = emitted
                            if (n.get('retainedOpposedStem') and fragment_start == n['start']
                                    and fragment_end == n['end'] and emitted.findtext('type') == 'eighth'
                                    and emitted.findtext('stem') == 'down' and emitted.find('tie') is None):
                                self.opposed_stems.append((column_head, emitted.find('stem')))
                            if (n.get('crossedSixteenth') and fragment_start == start and fragment_end == end
                                    and n.get('retainedVisualSize') != 'CUE'
                                    and all(h['retainedStemDirection'] == (-1 if n['staffIndex'] == 0 else 1)
                                            for h in chord)
                                    and start == n['start'] and end == n['end']):
                                self.crossed_heads.add(emitted)
                            if ci == 0 and fragment_start in nested:
                                nested_tuplet_mark(emitted, 2, 'start', (6, 4), '16th')
                            if ci == 0 and fragment_end in nested_releases:
                                nested_tuplet_mark(emitted, 2, 'stop')
                                nested_tuplet_mark(emitted, 1, 'stop')
                            mark = n.get('retainedPrintedString')
                            if fragment_start == n['start'] and mark is not None:
                                owner = n['sourceIdentity']
                                if owner in self.printed_string_attacks:
                                    raise ValueError('A printed string mark has two written attacks')
                                self.printed_string_attacks[owner] = emitted, mark
                            edge = pair_edges.get((fragment_start, fragment_end))
                            tuplet_mark = None
                            if edge is None:
                                edge, tuplet_mark = mixed_edges.get(
                                    (voice, fragment_start, fragment_end), (None, None))
                            if ci == 0 and edge is not None:
                                notations = emitted.find('notations')
                                if notations is None:
                                    notations = element(emitted, 'notations')
                                tuplet = element(notations, 'tuplet', type=edge, number=1)
                                if edge == 'start' and tuplet_mark in ('NUMBERED', 'NUMBERED_CURVED_BELOW'):
                                    tuplet.set('show-number', 'actual')
                                    if tuplet_mark == 'NUMBERED_CURVED_BELOW':
                                        tuplet.set('placement', 'below')
                                        tuplet.set('bracket', 'yes')
                                        tuplet.set('line-shape', 'curved')
                                elif edge == 'start' and tuplet_mark == 'UNNUMBERED':
                                    tuplet.set('show-number', 'none')
                                    tuplet.set('bracket', 'no')
                            if ci == 0 and (n.get('tupletActualNotes'), n.get('tupletNormalNotes')) != (9, 4) and n['retainedTupletRatio'] and all(head['retainedTupletRatio']
                                               and (head['tupletActualNotes'], head.get('tupletNormalNotes', 1))
                                               == (n['tupletActualNotes'], n.get('tupletNormalNotes', 1))
                                               for head in chord[1:]):
                                eligible_tuplets.add(emitted)
                            self.octave_owned[emitted] = 0 if event_kind(n) == 'UNPITCHED' else n.get('octaveShift', 0)
                            if n['hasSourceAccidental']:
                                self.accidental_source_marks.add(emitted)
                            if fragment_start == n['start'] and n['sourceIdentity'] in self.requested_slur_owners:
                                self.slur_attacks[n['sourceIdentity']] = emitted
                            if (ci == 0 and n['sourceIdentity'] in self.beamed_owners
                                    and start == fragment_start and end == fragment_end
                                    and all(head['start'] == start and head['end'] == end
                                            and not head.get('durationFallback', False)
                                            and not head.get('retainedTremolo')
                                            and head.get('retainedVisualSize') != 'CUE'
                                            for head in chord)):
                                owners = frozenset(head['sourceIdentity'] for head in chord)
                                self.rendered_beam_columns[owners] = beam_export.WrittenColumn(
                                    emitted, part_id, index, voice, start, end, printed_rest_start=printed_rest_start)
                        emit_graces(measure, index, chord, True, fragment_end, bar['key']<0)
                        fragment_start = fragment_end
                    cursor = end
                if cursor < b:
                    last_chord = ordered[-1][1] if ordered else ()
                    rest_values = {n.get('retainedFollowingRest', 0) for n in last_chord}
                    printed = ticks(rest_values.pop()) if len(rest_values) == 1 else 0
                    tail = b - cursor - printed
                    step = DIVISIONS // 6
                    relay = (not printed and last_chord and len(rest_owners) >= 4
                             and tail % (3 * step) == 0
                             and not any(cursor <= x < b and (x, y) not in rest_owners
                                         for x, y in bar_printed_rests)
                             and not any(cursor <= s['start'] < b for s in rest_symbols)
                             and all(rest_owners.get((at, at + step), voice) != voice
                                     for at in range(cursor, b, 3 * step)))
                    if relay or ((voice, index) in mixed_bars and tail == step):
                        if printed:
                            emit_rest_gap(measure, cursor, cursor + printed, voice, rest_symbols, literal_edges)
                        forward = element(measure, 'forward')
                        element(forward, 'duration', tail)
                        element(forward, 'voice', voice)
                    else:
                        emit_rest_gap(measure, cursor, b, voice, rest_symbols, gap_edges, **gap_options)
                if eligible_tuplets:
                    write_inferred_tuplets(measure[first_voice_element:], eligible_tuplets)
            plays = bar['rightRepeat']
            style = 'light-heavy' if plays is not None else bar.get('rightBarline')
            if style or bar['endingStop']:
                right = element(measure, 'barline', location='right')
                if style:
                    element(right, 'bar-style', style)
                if bar['endingStop']:
                    number, close = bar['endingStop']
                    element(right, 'ending', number=number, type=close)
                if plays is not None:
                    repeat = element(right, 'repeat', direction='backward')
                    if plays != 2:
                        repeat.set('times', str(plays))
        if staff_spans:
            emitted_measures = part.findall('measure')
            self.octave_staff_spans[part] = [(emitted_measures[first:last + 1], shift, bounds)
                                        for first, last, shift, bounds in staff_spans]

    def finish_notation(self, written_pitch):
        """Resolve links and spelling against the final part layout."""
        from . import octave_shift_export, slur_export
        from .part_pitch import notation

        beam_export.write(self.staff_beam_runs, self.rendered_beam_columns)
        for column_head, stem in self.opposed_stems:
            if column_head.findtext("beam[@number='1']") == 'begin':
                stem.text = 'double'
        if sum(map(len, self.octave_staff_spans.values())) != len(self.printed_octaves):
            raise ValueError('A printed octave span has no unique exported staff')
        octave_shift_export.apply(self.root, self.octave_owned, self.octave_measure_pages, self.octave_staff_spans,
                                  system_starts=self.octave_system_starts)
        joined = grand_staff_export.join(self.root, self.document['pages'], self.bars, DIVISIONS, self.labels,
                                         independent_pulses={part for _, part in self.exact_pulses},
                                         braced_accompaniment=self.braced_accompaniment)
        joined_pair = joined and self.single_shared_direction
        beam_export.finish_crossed_beams(self.root, self.crossed_heads, DIVISIONS)
        if joined_pair:
            upper_rests = [(r['start'], r['end']) for r in (*self.literal_rests, *self.full_rests)
                           if r.get('staffIndex') == 0 and r.get('staffCount') == 2]
            beam_export.finish_owned_crossings(self.root, self.printed_beams, self.rendered_beam_columns, DIVISIONS, upper_rests)
        elif joined and self.braced_accompaniment:
            upper_rests = [(r['start'], r['end']) for r in (*self.literal_rests, *self.full_rests)
                           if r.get('staffCount') in (2, 3) and r.get('staffIndex') == r['staffCount'] - 2]
            piano = self.root.find("part[@id='P2']")
            if piano is not None:
                beam_export.finish_owned_crossings(self.root, self.printed_beams, self.rendered_beam_columns, DIVISIONS,
                                                    upper_rests, part=piano)
                beam_export.finish_owned_piano_chains(piano, self.printed_beams, self.rendered_beam_columns, upper_rests)
        first_score = self.document['pages'][0].get('score', {})
        known_meter = 'initialMeter' in self.document or any(
            c.get('measureIndex') == 0 for c in first_score.get('meterChanges', []))
        known_key = 'initialKeyFifths' in self.document or any(
            c.get('measureIndex') == 0 for c in first_score.get('keyChanges', []))
        if self.evidence is not None and self.bars:
            known_meter = not self.bars[0]['provisionalMeter']
            known_key = not self.bars[0]['provisionalKey']
        part_nodes = {note: part for part in self.root.findall('part') for note in part.iter('note')}
        exported_slur_parts = {owner: part_nodes.get(note) for owner, note in self.slur_attacks.items()}
        self.retained_slurs = slur_export.classify(self.retained_slurs, self.document['pages'], self.events,
                                            self.retained_slur_ties, known_meter and known_key,
                                            exported_slur_parts)
        slur_export.apply(self.root, self.retained_slurs, self.slur_attacks, self.events)
        for tag in ('slide', 'glissando', 'wavy-line', 'hammer-on', 'pull-off'):
            slide_numbering.assign(self.root, tag)
        if len(self.printed_string_attacks) != self.printed_string_count:
            raise ValueError('A printed string mark has no written attack')
        for note, mark in self.printed_string_attacks.values():
            printed_string_export.write(note, mark)
        for measure, chords in self.open_harmonic_measures:
            harmonic_export.write_open_harmonics(measure, chords)
        neighbors = notation(self.root, self.bars, self.document["pages"], written_pitch, self.accidental_source_marks,
                               maps=self.part_maps, accompaniment=self.accompaniment)
        spelling_export.fill_required_accidentals(self.root, self.accidental_source_marks, self.octave_owned, neighbors)
        _apply_measure_layout(self.root, self.bars)
        _project_pulses(self.root, self.bars, self.exact_pulses, joined_pair,
                        self.physical_bars, self.physical_to_output)


def _apply_measure_layout(root, bars):
    # Staff joining requires attributes first. Apply layout once per final measure.
    for part in root.findall('part'):
        previous_key = None
        for i, measure in enumerate(part.findall('measure')):
            active_key = measure.findtext('attributes/key/fifths')
            bar = bars[i]
            # Spelling needs the active key in each measure. Once staff joining
            # and spelling are complete, MusicXML carries both signatures forward.
            attributes = measure.find('attributes')
            # Retain effective values for interchange and playback without
            # drawing an unproved signature over the printed music.
            if bar['provisionalKey']:
                attributes.find('key').set('print-object', 'no')
            if bar['provisionalMeter']:
                attributes.find('time').set('print-object', 'no')
            if i:
                prior = bars[i - 1]
                if active_key == previous_key and bar['provisionalKey'] == prior['provisionalKey']:
                    attributes.remove(attributes.find('key'))
                if (not bar['printedMeter'] and tuple(bar['meter']) == tuple(prior['meter'])
                        and bar['provisionalMeter'] == prior['provisionalMeter']):
                    attributes.remove(attributes.find('time'))
            previous_key = active_key
            left = measure.find("barline[@location='left']")
            if left is not None:
                measure.remove(left)
                measure.insert(0, left)
            if i and bar['sourcePageIndex'] != bars[i-1]['sourcePageIndex']:
                measure.insert(0, ET.Element('print', {'new-page': 'yes'}))
            elif bar['systemBreak']:
                measure.insert(0, ET.Element('print', {'new-system': 'yes'}))


def _project_pulses(root, bars, exact_pulses, joined_pair, physical_bars, physical_to_output):
    copies = navigation_export.measure_repeats(root, bars)
    if exact_pulses:
        # Rebase each physical fragment's written pulse onto the joined
        # measure's beat origin before recovering its exact clock.
        projected = defaultdict(set)
        staff_grids, conflicts = {}, set()
        for (physical, part_id), pulses in exact_pulses.items():
            written = physical_to_output[physical]
            shift = Fraction(physical_bars[physical]['start'] - bars[written]['start'], DIVISIONS)
            target = written, 'P1' if joined_pair else part_id
            for beat, count, split in pulses:
                # Two staves may subdivide the same beat independently. Keep the
                # original staff identity until competing readings are excluded.
                slot = written, part_id, beat + shift
                if staff_grids.setdefault(slot, (count, split)) != (count, split):
                    conflicts.add(target)
                projected[target].add((beat + shift, count, split))
        for part in root.findall('part'):
            staff = part.get('id', '')
            for i, measure in enumerate(part.findall('measure')):
                # A simile copies the rounded XML first, then needs the original
                # rational endpoints on its own local direction and voice clock.
                origin = copies.get(i, i), staff
                pulses = projected.get(origin)
                if pulses and origin not in conflicts:
                    _exact_pulse_measure(measure, pulses)


def _save_musicxml(root, path, tab_tunings):
    # The silent TAB staff copies the already recovered written clock.
    if len(tab_tunings) == 1 and None not in tab_tunings:
        printed_tab_export.project(root, next(iter(tab_tunings)))
    # Check the final spelling after transposition. C-flat in octave zero
    # is valid even though its MIDI value is below 12.
    if any(not 0 <= int(node.text) <= 9 for node in root.iter('octave')):
        raise ValueError('Pitch octave is outside MusicXML 0..9')
    ET.indent(root)
    # Finish serialization and close the file before replacing a previous export.
    target = Path(path).resolve()
    if target.exists() and (not target.is_file() or not os.access(target, os.W_OK)):
        raise PermissionError(f'Not a writable MusicXML file: {target}')
    with TemporaryDirectory(prefix='.score-reader-xml-', dir=target.parent) as folder:
        pending = Path(folder) / 'score.musicxml'
        ET.ElementTree(root).write(pending, encoding='utf-8', xml_declaration=True)
        if target.exists():
            pending.chmod(target.stat().st_mode & 0o777)
        pending.replace(target)
