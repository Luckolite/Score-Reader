# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Serialize individual notes, rests, and written directions to MusicXML."""
from copy import deepcopy
from decimal import Decimal
import math
import re
import xml.etree.ElementTree as ET

from . import (
    articulation_export, bow_export, fingering_export, guitar_export, harmonic_export,
    ornament_export, parenthesized_note_group, printed_tab_export,
)
from .musicxml_notation import DIVISIONS, PULSE_TYPES, duration_parts, element, note_type, ticks
from .printed_chord_export import write_harmony
from .typed_events import event_kind


def metric_pulse(value):
    for i, name in enumerate(PULSE_TYPES):
        for dots, scale in enumerate((1, 1.5, 1.75)):
            if value == math.ldexp(4, -i)*scale:
                return name, dots
    raise ValueError('Unsupported MusicXML metric pulse')


def tempo_mark(tempo):
    """Printed pulse and rate; sound tempo remains quarter notes per minute."""
    bpm, pulse = tempo['bpm'], tempo.get('beatUnit', 1)
    if (type(bpm) not in (int, float) or not math.isfinite(bpm) or not 15 <= bpm <= 1600
            or type(pulse) not in (int, float) or not math.isfinite(pulse) or not 0 < pulse <= 4):
        raise ValueError('Invalid printed tempo')
    for i, name in enumerate(PULSE_TYPES):
        for dots, scale in enumerate((1, 1.5, 1.75)):
            unit = math.ldexp(4, -i) * scale
            if abs(unit - pulse) < 1e-9:
                return name, dots, bpm / unit
    # Match ScoreTempoMark: unsupported pulses use an equivalent quarter mark.
    return 'quarter', 0, bpm


def is_staff_technique(mark):
    evidence = mark.get('evidence', [])
    return (mark.get('kind') == 'UNRESOLVED_DIRECTION'
            and mark.get('qualifierText') in ('staff-text-below', 'staff-text-above')
            and len(evidence) == 1 and evidence[0].get('sourceId') == 'printed-expression-word'
            and re.fullmatch(r'(?:pizz[.]?|arco|jeté|slap|port\.|solo|tutti|espr\.|'
                             r'(?:1st|2nd|first|second)\s+time\s+sul\s+(?:ponticello|tasto)\.?|'
                             r'(?:una\s+corda|tre\s+corde|mezza\s+voce|poco\s+espress(?:ivo)?)\.?)',
                             (evidence[0].get('printedText') or '').strip().casefold()) is not None
            and evidence[0].get('staffIndex') == mark.get('staffIndex')
            and evidence[0].get('staffCount') == mark.get('staffCount'))


def expression_direction(measure, mark, offset, *, playback_bpm=None):
    if write_harmony(measure, mark, offset):
        return
    kind = mark['kind']
    caption = mark.get('_neutralRestCaption', False)
    below_bow_caption = kind == 'UNRESOLVED_DIRECTION' and any(
        row.get('sourceId') == 'printed-expression-below-bow-caption'
        and row.get('printedText', '').strip().lower() == 'segue'
        and row.get('staffIndex') == mark.get('staffIndex')
        and row.get('staffCount') == mark.get('staffCount')
        for row in mark.get('evidence', []))
    hairpin_caption = (kind == 'UNRESOLVED_DIRECTION'
                       and (mark.get('eventId') or '').startswith('printed-hairpin-caption:'))
    below = (caption or below_bow_caption or hairpin_caption or kind in ('PEDAL_DOWN', 'PEDAL_UP')
             or kind == 'UNRESOLVED_DIRECTION' and mark.get('staffCount') == 1
             and mark.get('qualifierText') == 'printed-word-below'
             or is_staff_technique(mark) and mark['qualifierText'] == 'staff-text-below')
    direction = element(measure, 'direction', placement='below' if below else 'above')
    type_node = element(direction, 'direction-type')
    if mark.get('_printedPedal'):
        direction.set('placement', 'below')
        element(type_node, 'pedal', **mark['_printedPedal'])
    elif mark.get('_hairpin'):
        direction.set('placement', 'below')
        tip = {'niente': 'yes'} if mark.get('_niente') and mark['_hairpin'] == 'crescendo' else {}
        element(type_node, 'wedge', type=mark['_hairpin'], number=mark['_hairpinNumber'], **tip,
                **mark.get('_hairpinGeometry', {}))
    elif mark.get('_lexicalHairpin'):
        direction.set('placement', 'below')
        element(type_node, 'words', mark['_lexicalHairpin'])
    elif mark.get('_absoluteDynamic'):
        direction.set('placement', 'below')
        caption = mark.get('_suddenDynamic')
        if caption and caption['before']:
            element(type_node, 'words', caption['qualifier']+' ')
            type_node = element(direction, 'direction-type')
        element(element(type_node, 'dynamics'), mark['_absoluteDynamic'])
        if caption and not caption['before']:
            element(element(direction, 'direction-type'), 'words', ' '+caption['qualifier'])
    elif kind in ('PEDAL_DOWN', 'PEDAL_UP'):
        literal = (mark.get('targetEventId') or '').startswith('expression-column:') and any(
            e.get('sourceId') == 'printed-expression-word' for e in mark.get('evidence', []))
        if literal:
            printed = next((e['printedText'] for e in mark.get('evidence', []) if e.get('printedText')), None)
            if not printed:
                measure.remove(direction)
                return
            element(type_node, 'words', printed)
        elif (mark.get('targetEventId') or '').startswith('pedal-glyph-column-v1:'):
            down = kind == 'PEDAL_DOWN'
            if mark.get('_pairedPedalGlyph'):
                element(type_node, 'pedal', type='start' if down else 'stop', line='no', sign='yes')
            else:
                element(type_node, 'symbol', 'keyboardPedalPed' if down else 'keyboardPedalUp')
        else:
            element(type_node, 'pedal', type='start' if kind == 'PEDAL_DOWN' else 'stop',
                    line='yes', sign='yes' if mark.get('_signedPedalLine') else 'no')
    elif kind == 'METRIC_MODULATION':
        fields = mark.get('qualifierText', '').split(':')
        if len(fields) != 3 or fields[0] != 'metric-pulse-v1':
            raise ValueError('Metric relationship has no explicit pulse pair')
        metronome = element(type_node, 'metronome')
        for encoded in fields[1:]:
            name, dots = metric_pulse(float(encoded))
            element(metronome, 'beat-unit', name)
            for _ in range(dots):
                element(metronome, 'beat-unit-dot')
    elif kind in ('SFORZANDO', 'SFORZATO', 'SFORZANDO_PIANO'):
        name = {'SFORZANDO': 'sf', 'SFORZATO': 'sfz', 'SFORZANDO_PIANO': 'sfp'}[kind]
        if kind == 'SFORZATO' and any(
                evidence.get('printedText', '').strip().casefold() == 'fz' for evidence in mark.get('evidence', ())):
            name = 'fz'
        element(element(type_node, 'dynamics'), name)
    else:
        fallback = {'RITARDANDO': 'rit.', 'RALLENTANDO': 'rall.', 'RITENUTO': 'ritenuto',
                    'ACCELERANDO': 'accel.', 'A_TEMPO': 'a tempo', 'TEMPO_PRIMO': 'tempo primo',
                    'SAME_TEMPO': "l'istesso tempo", 'FERMATA': 'fermata', 'BREATH': 'breath', 'CAESURA': 'caesura'}
        printed = next((e['printedText'] for e in mark.get('evidence', []) if e.get('printedText')), fallback.get(kind))
        if printed is None:
            measure.remove(direction)
            return
        element(type_node, 'words', printed)
    offset_node = element(direction, 'offset', offset)
    if playback_bpm is not None:
        offset_node.set('sound', 'yes')
        element(direction, 'sound', tempo=str(playback_bpm))


def emit_note(measure, duration, voice, event=None, chord=False, stop=False, start=False, flats=False,
              gliss_start=False, gliss_stop=False, slide_start=False, slide_stop=False, fragment_end=None, rest_symbols=(), full_measure=False,
              articulation_flags=0, attack_fragment=True, grace=None, bow_direction=None,
              hidden_rest=False, source_stem=0):
    artificial = event.get('retainedArtificialHarmonic') if event else None
    open_touch = event.get('retainedCompoundOpenHarmonic') if event else None
    written_harmonic = artificial or open_touch
    third = event.get('artificialHarmonicThird') is True if event else False
    fourth_stem = event.get('retainedCompoundFourthStem') if event else None
    fourth_touch_stem = event.get('retainedCompoundFourthTouchStem') if event else None
    beamed_fourth = event and event.get('beamedArtificialHarmonicFourth') is True
    beamed_triplet = beamed_fourth and harmonic_export.beamed_fourth_triplet(event)
    dotted_fourth = beamed_fourth and harmonic_export.dotted_beamed_fourth(event)
    third_hook_fourth = beamed_fourth and harmonic_export.third_hook_fourth(event)
    beamed_open = bool(open_touch and event.get('beamedOpenStringHarmonic') is True)
    closing_half = bool(artificial and event.get('closingHarmonicHalf') is True)
    whole_fourth = bool(artificial and event.get('stemlessWholeArtificialHarmonicFourth') is True)
    if written_harmonic:
        harmonic_duration = (DIVISIONS // 3 if beamed_triplet else 3 * DIVISIONS // 8 if dotted_fourth
                             else DIVISIONS // 8 if third_hook_fourth
                             else 4 * DIVISIONS if whole_fourth
                             else 2 * DIVISIONS if closing_half
                             else ticks(event['durationBeats']) if beamed_open
                             else DIVISIONS // 4 if beamed_fourth else DIVISIONS)
        if (duration != harmonic_duration or duration != event['end'] - event['start']
                or chord and not (third or fourth_stem or open_touch) or grace is not None
                or stop and not (artificial and event.get('tie_stop'))
                or start and not (artificial and event.get('tie_start'))
                or not attack_fragment or event.get('durationFallback') or event.get('retainedTremolo')):
            raise ValueError('Printed harmonic requires one complete written attack')
        carrier = element(measure, 'note', **{'print-object': 'no'})
        if chord:
            element(carrier, 'chord')
        harmonic_export.pitch_element(carrier, artificial[2] if artificial else open_touch[1])
        element(carrier, 'duration', duration)
        # The hidden pitch sounds. Its visible cue head carries the engraved arc.
        for active, kind in ((stop, 'stop'), (start, 'start')):
            if active:
                element(carrier, 'tie', type=kind)
        element(carrier, 'voice', voice)
        if beamed_triplet or dotted_fourth or third_hook_fourth or beamed_open or closing_half or whole_fourth:
            note_type(carrier, duration, event)
        else:
            element(carrier, 'type', '16th' if beamed_fourth else 'quarter')
        harmonic_export.harmonic_role(carrier, 'artificial' if artificial else 'natural', 'sounding-pitch')
    node = element(measure, 'note', **({'print-object': 'no'} if hidden_rest else {}))
    if written_harmonic:
        # The hidden carriers sound; full-size cue notes retain the printed heads.
        element(node, 'cue')
        element(node, 'chord')
    if grace is not None:
        marker = element(node, 'grace')
        if not chord:
            marker.set('steal-time-previous' if grace['afterGrace'] else 'steal-time-following',
                       str(grace['stealPercent']).removesuffix('.0'))
        if grace.get('graceSlash'):
            marker.set('slash', 'yes')
    if chord and not written_harmonic:
        element(node, 'chord')
    if event is None:
        element(node, 'rest', **({'measure': 'yes'} if full_measure else {}))
    elif event_kind(event) == 'UNPITCHED':
        identity = element(node, 'unpitched')
        element(identity, 'display-step', event['displayStep'])
        element(identity, 'display-octave', event['displayOctave'])
    else:
        midi = event['midi']
        names = (('C', 0), ('D', -1), ('D', 0), ('E', -1), ('E', 0), ('F', 0),
                 ('G', -1), ('G', 0), ('A', -1), ('A', 0), ('B', -1), ('B', 0)) if flats else (
                 ('C', 0), ('C', 1), ('D', 0), ('D', 1), ('E', 0), ('F', 0),
                 ('F', 1), ('G', 0), ('G', 1), ('A', 0), ('A', 1), ('B', 0))
        step, alter = names[midi % 12]
        step, alter, octave = event.get('retainedSpelling') or (step, alter, midi // 12 - 1)
        harmonic_export.pitch_element(node, written_harmonic[0] if written_harmonic else (step, alter, octave))
    if grace is None:
        element(node, 'duration', duration)
    for active, kind in ((stop, 'stop'), (start, 'start')):
        if active and not written_harmonic:
            element(node, 'tie', type=kind)
    if event and event.get('durationFallback'):
        element(node, 'footnote', 'Estimated duration from interpretation')
    element(node, 'voice', voice)
    paired = event.get('retainedTremolo') if event else None
    if full_measure:
        element(node, 'type', 'whole')
    else:
        if paired and (grace is not None or stop or start or duration != event['end'] - event['start']):
            raise ValueError('Paired tremolo requires an unsplit original endpoint')
        note_type(node, duration * 2 if paired else duration, event)
        if paired and paired.get('canonicalClockPolicy'):
            modification = node.find('time-modification')
            if modification is None:
                modification = element(node, 'time-modification')
                element(modification, 'actual-notes', 2)
                element(modification, 'normal-notes', 1)
            else:
                actual_node = modification.find('actual-notes')
                actual_node.text = str(int(actual_node.text) * 2)

    if event and event.get('retainedVisualSize') == 'CUE' and node.find('type') is not None:
        node.find('type').set('size', 'grace-cue' if grace is not None else 'cue')
    if grace is not None and node.find('type') is None:
        raise ValueError('Grace note has no exact written type')
    if event and attack_fragment and event.get('retainedAccidental') is not None:
        mark = ET.Element('accidental')
        mark.text = event['retainedAccidental']
        modification = node.find('time-modification')
        node.insert(list(node).index(modification) if modification is not None else len(node), mark)
    mixed = event and event.get('mixedHarmonicQuarter') is True
    closing_stem = 'up' if event and (event.get('closingHarmonicQuarter') is True or closing_half) else None
    printed_stem = event.get('retainedMixedHarmonicStem', 'down') if mixed else (event.get('retainedBeamedHarmonicStem') if beamed_fourth
                                         else fourth_stem or fourth_touch_stem or closing_stem)
    if event and event.get('retainedPrintedVoiceSide'):
        printed_stem = 'up' if event['retainedPrintedVoiceSide'] < 0 else 'down'
    if beamed_open and not printed_stem:
        printed_stem = event['retainedBeamedOpenStem']
    filled = paired and paired.get('printedFilled')
    if filled and paired.get('printedStem') in (-1, 1):
        printed_stem = 'down' if paired['printedStem'] < 0 else 'up'
    if (not printed_stem and source_stem and attack_fragment and fragment_end in (None, event['end'])
            and not written_harmonic
            and not event.get('durationFallback') and node.findtext('type') not in (None, 'whole', 'breve', 'long', 'maxima')):
        printed_stem = 'up' if source_stem > 0 else 'down'
    if printed_stem:
        element(node, 'stem', printed_stem)
    effect = event.get('guitarEffect') if event and attack_fragment else None
    if effect and effect.get('type', 'none') == 'none' and not effect.get('vibrato') and not effect.get('palmMute'):
        guitar_export.validate(effect)
        effect = None
    if event is not None and (event_kind(event) == 'UNPITCHED' or effect and effect.get('type') == 'dead'):
        element(node, 'notehead', 'x')
    elif filled:
        element(node, 'notehead', 'normal', filled='yes')
    ornament_flags = event.get('retainedOrnamentFlags', 0) if event and attack_fragment else 0
    trill_wave_start = event.get('trillWaveStart') if event and attack_fragment else None
    trill_wave_stop = event.get('trillWaveStop') if event else None
    if trill_wave_stop and fragment_end != event['end']:
        trill_wave_stop = None
    symbols = [mark for mark in (event.get('releaseSymbols', []) if event else rest_symbols)
               if mark['release'] == fragment_end]
    paired = event.get('retainedTremolo') if event else None
    arpeggio = bool(event and event.get('retainedArpeggio') and attack_fragment and grace is None)
    left_pizz = bool(event and event.get('retainedLeftHandPizzicato') and attack_fragment and grace is None)
    natural_harmonic = bool(event and event.get('retainedNaturalHarmonic') and attack_fragment and grace is None)
    fall_off = bool(event and event.get('retainedFallOff') and fragment_end == event['end'] and grace is None)
    parenthesis_left = event.get('retainedParenthesisStart') if event and attack_fragment and grace is None else None
    parenthesis_right = (event.get('retainedParenthesisStop')
                         if event and event.get('retainedParenthesisStop') and grace is None
                         and fragment_end == event['end'] else None)
    fingering = event.get('retainedFingering') if event and attack_fragment and grace is None else None
    fret_start = event.get('fretStart') if event and attack_fragment else None
    fret_stop = event.get('fretStop') if event and attack_fragment else None
    if stop or start or effect or fret_start or symbols or gliss_start or gliss_stop or slide_start or slide_stop or articulation_flags or ornament_flags or trill_wave_start or trill_wave_stop or paired or arpeggio or natural_harmonic or left_pizz or fall_off or parenthesis_left or parenthesis_right or bow_direction is not None or fingering is not None:
        notation = element(node, 'notations')
        if arpeggio:
            element(notation, 'arpeggiate')
        for endpoint, left in ((parenthesis_left, True), (parenthesis_right, False)):
            if endpoint is not None:
                f32 = parenthesized_note_group.f32
                decimal = lambda value: format(Decimal(str(f32(value))), 'f')
                # The reference staff is 7 mm high. MusicXML font sizes use points.
                size_points = endpoint['height'] / 1.6 * (7 * 72 / 25.4)
                element(notation, 'other-notation', 'music-sheets-parenthesis-group:' + endpoint['id'],
                        type='start' if left else 'stop', number=endpoint['number'],
                        id=endpoint['id'] + ('-left' if left else '-right'),
                        smufl='noteheadParenthesisLeft' if left else 'noteheadParenthesisRight',
                        **{'relative-x': decimal(endpoint['x'] * 10),
                           'relative-y': decimal(-endpoint['y'] * 10),
                           'font-size': decimal(size_points)})
        if left_pizz:
            element(element(notation, 'technical'), 'stopped', smufl='pluckedLeftHandPizzicato')
        if natural_harmonic:
            element(element(notation, 'technical'), 'harmonic')
            element(notation.find('technical/harmonic'), 'natural')
        if fall_off:
            articulations = notation.find('articulations')
            if articulations is None:
                articulations = element(notation, 'articulations')
            element(articulations, 'falloff', **{'line-shape': 'curved', 'line-type': 'solid'})
        if paired and not chord:
            element(element(notation, 'ornaments'), 'tremolo', paired['strokes'], type=paired['type'])
        for active, kind in ((stop, 'stop'), (start, 'start')):
            if active:
                element(notation, 'tied', type=kind)
        for active, kind in ((gliss_stop, 'stop'), (gliss_start, 'start')):
            if active:
                element(notation, 'glissando', type=kind,
                        number=event['gliss_'+kind], **{'line-type':'wavy'})
        for active, kind in ((slide_stop, 'stop'), (slide_start, 'start')):
            if active:
                element(notation, 'slide', type=kind, number=event['slide_'+kind], **{'line-type':'solid'})
        if fret_stop:
            guitar_export.write_link(notation, 'stop', fret_stop)
        if fret_start:
            guitar_export.write_link(notation, 'start', fret_start)
        if effect:
            guitar_export.write(notation, effect, linked=bool(fret_stop))
        if articulation_flags:
            articulation_export.write(notation, articulation_flags)
        if bow_direction is not None:
            bow_export.write(notation, bow_direction)
        if fingering is not None:
            fingering_export.write(notation, fingering)
        if ornament_flags or trill_wave_start or trill_wave_stop:
            ornament_export.write(notation, ornament_flags, trill_wave_start, trill_wave_stop)
        for symbol in symbols:
            kind = symbol['kind']
            if kind == 'FERMATA':
                element(notation, 'fermata', type='inverted' if symbol.get('inverted') else 'upright')
            else:
                articulations = notation.find('articulations')
                if articulations is None:
                    articulations = element(notation, 'articulations')
                element(articulations, 'caesura' if kind == 'CAESURA' else 'breath-mark',
                        None if kind == 'CAESURA' else symbol.get('value', 'comma'))
    if event and attack_fragment and event.get('retainedTabFret') is not None:
        printed_tab_export.write(node, event['retainedTabFret'])
    fingers = (event.get('retainedMixedHarmonicFingering')
               or event.get('retainedCompoundHarmonicFingering')) if event else None
    if open_touch:
        node.find('type').set('size', 'full')
        head = ET.Element('notehead', {'filled': 'no'})
        head.text = 'diamond'
        notations = node.find('notations')
        node.insert(list(node).index(notations) if notations is not None else len(node), head)
        technical = harmonic_export.harmonic_role(node, 'natural', 'touching-pitch')
        if fingers:
            base_finger, touch_finger, side = fingers
            element(technical, 'fingering', touch_finger, placement=side)
            element(technical, 'fingering', base_finger, placement=side)
        elif beamed_open:
            element(technical, 'fingering', '0', placement='below')
        elif (mixed or fourth_touch_stem and technical.find('fingering') is None
              and not event.get('retainedNaturalHarmonicWithoutZero')):
            element(technical, 'fingering', '0',
                    placement='below' if (event.get('mixedHarmonicLowerZero')
                                          or event.get('retainedCompoundFourthLowerZero')) else 'above')
    # Print the second head without a second sounding note or another beam.
    if (event and event.get('retainedSharedUnison') and not chord and not written_harmonic
            and grace is None and attack_fragment and not stop and not start
            and node.find('pitch') is not None and node.findtext('type') in ('eighth', '16th')):
        twin = element(measure, 'note')
        twin.set('relative-x', '-11')
        element(twin, 'cue')
        element(twin, 'chord')
        for part in node:
            if part.tag in ('pitch', 'duration', 'voice', 'type', 'staff'):
                twin.append(deepcopy(part))
        twin.find('type').set('size', 'full')
    if artificial:
        node.find('type').set('size', 'full')
        base_technical = harmonic_export.harmonic_role(node, 'artificial', 'base-pitch')
        if fingers:
            element(base_technical, 'fingering', fingers[0], placement=fingers[2])
        touched = element(measure, 'note')
        if 'retainedHarmonicHeadOffset' in event:
            offset = str(event['retainedHarmonicHeadOffset'])
            node.set('relative-x', offset)
            touched.set('relative-x', offset)
        element(touched, 'cue')
        element(touched, 'chord')
        harmonic_export.pitch_element(touched, artificial[1])
        element(touched, 'duration', duration)
        element(touched, 'voice', voice)
        if beamed_triplet or dotted_fourth or third_hook_fourth or closing_half or whole_fourth:
            note_type(touched, duration, event)
            touched.find('type').set('size', 'full')
        else:
            element(touched, 'type', '16th' if beamed_fourth else 'quarter', size='full')
        if beamed_fourth and event.get('retainedHarmonicTouchAccidental') is not None:
            mark = element(touched, 'accidental', event['retainedHarmonicTouchAccidental'])
            if beamed_triplet:
                touched.remove(mark)
                touched.insert(list(touched).index(touched.find('time-modification')), mark)
        elif mixed and fingers and not third and not event.get('retainedReversedStoppedPair'):
            element(touched, 'accidental', 'sharp')
        if mixed or fourth_stem or beamed_fourth or closing_stem:
            element(touched, 'stem', printed_stem)
        element(touched, 'notehead', 'diamond',
                **({'filled': 'no'} if mixed or fourth_stem or beamed_fourth or closing_stem or whole_fourth
                   else {'filled': 'yes'} if third else {}))
        technical = harmonic_export.harmonic_role(touched, 'artificial', 'touching-pitch')
        if fingers:
            element(technical, 'fingering', fingers[1], placement=fingers[2])
    return node


def emit_rest_gap(measure, start, end, voice, symbols, literal_edges=(), *,
                  sounding=(), primary=True, printed_rests=(), claimed_rests=None, display_rests=None,
                  crossed=(), staff=None, bar=None, parallel_whole=False):
    printed = [span for span in printed_rests
               if start <= span[0] < span[1] <= end and span not in claimed_rests] if claimed_rests is not None else []
    # A beamed line can enter or leave the other staff at a bar edge.
    # Advance only through a complete run, keeping printed rest evidence authoritative.
    step = DIVISIONS // 4
    if (crossed and primary and staff in (0, 1) and not printed and not sounding
            and not any(s['start'] < end and s['release'] > start for s in symbols)
            and (end - start) % step == 0
            and ((start == bar[0] and (staff, end, end + step) in crossed)
                 or (end == bar[1] and (staff, start - step, start) in crossed))
            and ((1 - staff, end - step, end) in crossed if start == bar[0]
                 else (1 - staff, start, start + step) in crossed)
            and (parallel_whole or all((1 - staff, at, at + step) in crossed
                                       for at in range(start, end, step)))):
        forward = element(measure, 'forward')
        element(forward, 'duration', end - start)
        element(forward, 'voice', voice)
        return
    if printed:
        claimed_rests.update(printed)
    boundaries = ({start, end}
                  | {value for symbol in symbols for value in (symbol['start'], symbol['release'])
                     if start < value < end}
                  | {value for value in literal_edges if start < value < end})
    audible = [(max(start, a), min(end, b)) for a, b in sounding if a < end and b > start]
    edges = sorted(boundaries | {value for span in audible for value in span})
    run_start, hidden = start, None
    for a, b in zip(edges, edges[1:]):
        has_ink = (any(first <= a and b <= last for first, last in printed)
                   or any(symbol['start'] <= a and b <= symbol['release'] for symbol in symbols))
        next_hidden = not has_ink and (not primary or any(first < b and last > a for first, last in audible))
        if hidden is not None and (hidden != next_hidden or a in boundaries):
            _emit_rest_span(measure, run_start, a, voice, symbols, hidden, display_rests)
            run_start = a
        hidden = next_hidden
    if hidden is not None:
        _emit_rest_span(measure, run_start, end, voice, symbols, hidden, display_rests)


def _emit_rest_span(measure, start, end, voice, symbols, hidden, display_rests=None):
    for duration in duration_parts(end - start):
        at = start
        start += duration
        note = emit_note(measure, duration, voice, fragment_end=start, rest_symbols=symbols, hidden_rest=hidden)
        display = display_rests.get((at, start)) if display_rests and not hidden else None
        if display is not None:
            octave, step = divmod(display, 7)
            rest = note.find('rest')
            element(rest, 'display-step', 'CDEFGAB'[step])
            element(rest, 'display-octave', octave)
