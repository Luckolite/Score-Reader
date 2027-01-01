# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Standard MIDI preview writer; no synthesizer, sound bank or external dependency."""
import math
import struct
from bisect import bisect_left
from collections import defaultdict
from dataclasses import dataclass
from pathlib import Path
from .boundary_ties import resolve_boundary_ties
from .page_extent import bound_estimated_releases, performed_extent
from .printed_tab_capo import apply_capo
from .navigation import _project_navigation
from .source_tempo_clock import timed_changes
from .typed_events import event_kind, validate_export_event
from .staff_layout import playback as bind_staff_lanes, sound_staff
from .tie_owners import releasing_links, sound_lanes, tie_pitch
from .typed_performance import unpitched_intervals
from .guitar_effect import validate as validate_guitar, pitch_offset as guitar_pitch_offset
from .continuous_slide_curve import SlideClock
from .slide_performance import prepare_slides, resolve_slides
from .articulation_export import bind_performance_gates
from .rhythmic_feel import realize as realize_rhythmic_feel
from . import dynamic_performance, trill_performance


@dataclass(frozen=True)
class UnpitchedMidiPreview:
    """Explicit caller choice of percussion address, velocity and maximum gate in quarter beats.

    Channel 10 is reserved for this preview. Its note number is a percussion
    address, not the source note's pitch or a recovered instrument identity.
    No default mapping is provided. Written notation and score time stay intact.
    """
    percussion_note: int
    velocity: int
    gate_beats: float

    def __post_init__(self):
        if type(self.percussion_note) is not int or not 0 <= self.percussion_note <= 127:
            raise ValueError('Percussion preview address must be an integer 0..127')
        if type(self.velocity) is not int or not 1 <= self.velocity <= 127:
            raise ValueError('Percussion preview velocity must be an integer 1..127')
        if (type(self.gate_beats) not in (int, float) or not math.isfinite(self.gate_beats)
                or not 0 < self.gate_beats <= 128):
            raise ValueError('Percussion preview gate must be finite and positive, at most 128 quarter beats')


def _check_unpitched_clock(document, policy):
    unpitched = False
    for page in document['pages']:
        for note in page['events']:
            if validate_export_event(note, require_staff=True) != 'UNPITCHED':
                continue
            unpitched = True
            start, duration, extent = note['startBeat'], note['durationBeats'], page['totalBeats']
            if (any(type(value) not in (int, float) or not math.isfinite(value)
                    for value in (start, duration, extent)) or start < 0 or duration <= 0
                    or start + duration > extent + 1e-6):
                raise ValueError('An unpitched MIDI preview needs a finite span inside its page timeline')
    if unpitched:
        if not isinstance(policy, UnpitchedMidiPreview):
            raise ValueError('Unpitched MIDI export needs an explicit UnpitchedMidiPreview policy')
        for page in document['pages']:
            beats, extent = page['measureBeats'], page['totalBeats']
            if (any(type(value) not in (int, float) or not math.isfinite(value)
                    or not 0 < value <= 128 for value in beats)
                    or type(extent) not in (int, float) or not math.isfinite(extent)
                    or not math.isclose(sum(beats), extent, abs_tol=1e-6)):
                raise ValueError('Unpitched MIDI page extent must agree with finite written measures')
    return unpitched


def variable_length(value):
    if not 0 <= value <= 0x0FFFFFFF:
        raise ValueError("MIDI delta time exceeds four bytes")
    out = [value & 127]
    value >>= 7
    while value:
        out.insert(0, (value & 127) | 128)
        value >>= 7
    return bytes(out)


def performed_document(document, bpm=120):
    """Resolve the existing source/Java clocks without assigning a backend identity."""
    from .cue_caption import playback_document
    document = bound_estimated_releases(document)
    document = prepare_slides(trill_performance.bind(bind_performance_gates(apply_capo(playback_document(document)))))
    unpitched_intervals(document)
    from .part_pitch import sounding
    document = performed_extent(sounding(resolve_boundary_ties(document, align_braced_clock=True)))
    document = realize_rhythmic_feel(document)
    document, accompaniment_pages = bind_staff_lanes(document)
    if not math.isfinite(bpm) or not 15 <= bpm <= 400:
        raise ValueError("Initial BPM must be 15..400 quarter notes per minute")
    from .performance import _perform_expressions
    source, opening_bpm = document, bpm
    source_clocks = []
    expressive_document = _perform_expressions(document, bpm, source_clocks, accompaniment_pages)
    if expressive_document is None:
        document = _project_navigation(document, bpm, join_sustains=True)
    else:
        document, bpm = expressive_document, 120
    document = dynamic_performance.bind(source, resolve_slides(document),
                                        expressive_document is not None, opening_bpm, source_clocks,
                                        accompaniment_pages=accompaniment_pages)
    return document, bpm, expressive_document is not None


def performance_events(document, bpm=120, *, unpitched_preview=None):
    """Shared MIDI-performance clock/messages for notation and audio previews."""
    _check_unpitched_clock(document, unpitched_preview)
    document, bpm, expressive_document = performed_document(document, bpm)
    return _performance_events_prepared(document, bpm, expressive_document, unpitched_preview)


def _attack_reference(attack):
    if attack is None:
        return 1.
    if (not isinstance(attack, dict) or any(type(attack.get(k)) not in (int, float)
            or not math.isfinite(attack[k]) or attack[k] < 0 for k in ('gain', 'settledGain', 'seconds'))):
        raise ValueError('Performance attack must be finite and nonnegative')
    return max(attack['gain'], attack['settledGain'])


def _attack_controls(clock, start, end, attack, reference):
    """Map real-time gain samples to the final MIDI clock, including tempo crossings."""
    seconds_at, tick_at, _ = clock.timing
    begin = seconds_at(start)
    duration = seconds_at(end) - begin
    for index in range(0 if attack['seconds'] else 6, 7):
        age = attack['seconds'] * (index / 6)
        if age >= duration:
            break
        tick = round(tick_at(begin + age))
        if tick >= end:
            break
        gain = attack['gain'] + (attack['settledGain'] - attack['gain']) * (index / 6)
        yield tick, max(0, min(127, round(127 * (gain / reference))))


class _EmphasizedLane:
    """One note's attack over its staff level. Use the app's plateau and decay in elapsed seconds."""

    def __init__(self, lane, clock, start, emphasis):
        self.lane = lane
        self.seconds, self.tick, _ = clock.timing
        self.begin = self.seconds(start)
        self.emphasis = emphasis

    def samples(self, start, end):
        ticks = self.lane.samples(start, end) if self.lane else {start}
        for i in range(21):
            tick = round(self.tick(self.begin + .12 + .04*i))
            if tick >= end:
                break
            ticks.add(tick)
        return ticks

    def gain(self, tick):
        # Like a staff level (10**(dB/40)), velocity uses the square root of amplitude.
        age = max(0., self.seconds(tick) - self.begin - .12)
        factor = math.sqrt(1 + self.emphasis * math.exp(-age/.13))
        level = self.lane.gain(tick) if self.lane else 1.
        return min(127/80, factor * level)


def _performance_events_prepared(document, bpm, expressive_document, unpitched_preview=None):
    try:
        try:
            return _render(document, bpm, expressive_document, unpitched_preview, True)
        except _EmphasisPressure:
            # Release only the extra transient channels before giving up sustained staff curves.
            return _render(document, bpm, expressive_document, unpitched_preview, True, False)
    except _ChannelPressure:
        # Wide ensembles can exhaust independent CC11 channels. Preserve all attacks
        # and their levels in that case, with the original pitch/effect allocator.
        return _render(document, bpm, expressive_document, unpitched_preview, False)


class _ChannelPressure(Exception):
    pass


class _EmphasisPressure(Exception):
    pass


def _source_tone(note, start, end, step, effect, staff, controller):
    return [start, end, note['midi'], step, effect, note.get('glissando'), note.get('performanceAttack'),
            (staff, controller), note.get('_continuousSlide'), note.get('_articulationGate', 1.),
            note.get('_printedCueSilent', False), note.get('_trillUpperMidi'),
            note.get('_writtenFigure'), note.get('_writtenEmphasis', 0.)]


def _tied_tones(source_rows, ppq):
    # Stable sorting preserves source order at simultaneous attacks.
    source_rows.sort(key=lambda row: row['start'])
    tolerance, hidden_tolerance = ppq // 8, round(ppq * .04)
    links = releasing_links(source_rows, lambda row: sound_lanes(row, tolerance, hidden_tolerance),
            lambda old, row: row['gliss'] is None and old['gliss'] is None
            # A new marked slide is an attack; an unmarked tail may extend an existing slide.
            and row['continuous'] is None and row['effect'] == old['effect'])
    owners = []
    tones = []
    for index, row in enumerate(source_rows):
        # A linked predecessor has a strictly earlier onset.
        prior = owners[links[index]] if index in links else None
        # An unmarked tied middle note inherits the original sound's tremolo subdivision.
        if prior is not None and row['step'] != 0 and prior[3] != row['step']:
            prior = None
        if prior is not None:
            prior[1] = max(prior[1], row['end'])
            prior[10] = prior[10] and row['note'].get('_printedCueSilent', False)
            owners.append(prior)
        else:
            tone = _source_tone(row['note'], row['start'], row['end'], row['step'], row['effect'],
                                row['lane'][:2], row['controller'])
            tones.append(tone)
            owners.append(tone)
    return tones


def _render(document, bpm, expressive_document, unpitched_preview, sustain_levels, shape_emphasis=True):
    ppq = 480
    tempo = round(60_000_000 / bpm)
    events = [(0, 0, b"\xff\x51\x03" + tempo.to_bytes(3, "big"))]
    offset = 0.0
    tones = []
    percussion = []
    for interval in unpitched_intervals(document):
        note = interval['note']
        start = max(0, round(interval['startBeat']*ppq))
        written_end = max(start+1, round(interval['endBeat']*ppq))
        dead = (note.get('guitarEffect') or {}).get('type') == 'dead'
        gate = min(unpitched_preview.gate_beats, (interval['endBeat']-interval['startBeat'])*(.12 if dead else 1))
        end = min(written_end, start+max(1, round(gate*ppq)))
        attack = note.get('performanceAttack')
        reference = _attack_reference(attack)
        gain = reference*(.25 if dead else 1)
        velocity = 0 if gain == 0 else max(1, min(127, round(unpitched_preview.velocity*gain)))
        if velocity:
            percussion.append((start, end, unpitched_preview.percussion_note, velocity, attack, reference,
                               (note['staffCount'], note['staffIndex'])))
    # Most scores have no explicit continuations. In that case the attack
    # already owns its complete duration and needs no release index.
    has_ties = any(n.get('tiedFromPrevious') for page in document['pages'] for n in page['events'])
    source_rows = []
    for page in document["pages"]:
        if page.get('_resetInitialTempo'):
            events.append((round(offset * ppq), 0, b"\xff\x51\x03" + tempo.to_bytes(3, "big")))
        starts = [0.0]
        for beats in page["measureBeats"]:
            starts.append(starts[-1] + beats)
        for change, written in timed_changes(page):
            bar = change["measureIndex"]
            if written is None:
                written = page["measureBeats"][bar] * change["positionInMeasure"]
            beat = offset + starts[bar] + written
            micros = round(60_000_000 / change["bpm"])
            events.append((round(beat * ppq), 0, b"\xff\x51\x03" + micros.to_bytes(3, "big")))
        pedal_pair = page.get('_pedalPair') if expressive_document else None
        for note in sorted(page["events"], key=lambda n: n["startBeat"]):
            if event_kind(note) == 'UNPITCHED':
                continue
            pitch = note["midi"]
            if not 0 <= pitch <= 127:
                continue
            start = max(0, round((offset + note["startBeat"]) * ppq))
            end = max(start + 1, round((offset + note["startBeat"] + note["durationBeats"]) * ppq))
            sound = sound_staff(note)
            subdivision = note.get("tremoloBeats", 0)
            if subdivision not in (0, .5, .25, .125, .0625):
                raise ValueError("Unsupported tremolo subdivision")
            step = round(subdivision * ppq)
            gliss = note.get("glissando")
            if gliss is not None:
                if (not isinstance(gliss, dict) or gliss.get("style") != "white_keys"
                        or type(gliss.get("targetMidi")) is not int or not 0 <= gliss["targetMidi"] <= 127):
                    raise ValueError("Unsupported glissando performance")
                if step or note.get("guitarEffect"):
                    raise ValueError("Conflicting glissando performance")
            continuous = note.get('_continuousSlide')
            if continuous is not None:
                if (not isinstance(continuous, dict) or set(continuous) not in ({'sourceMidi'}, {'sourceMidi', 'gate'})
                        or type(continuous['sourceMidi']) is not int or not 0 <= continuous['sourceMidi'] <= 127
                        or type(continuous.get('gate', 1)) not in (int, float)
                        or continuous.get('gate', 1) not in (.28, .5, .75, 1.)
                        or gliss is not None or step or note.get('guitarEffect')
                        or note.get('tiedFromPrevious')):
                    raise ValueError('Unsupported conflicting continuous slide performance')
            # Dynamics belong to the staff. Pedal controllers belong to the instrument.
            controller, staff = sound if pedal_pair else (note['staffCount'], note['staffIndex'])
            if pedal_pair and controller == pedal_pair[2] and staff not in pedal_pair[:2]:
                controller = 0  # Shared dry channels never receive the piano controller.
            effect = note.get('guitarEffect', {})
            tied = note['tiedFromPrevious']
            if has_ties:
                source_rows.append({
                    'start': start, 'end': end, 'lane': (*sound, tie_pitch(note)), 'controller': controller,
                    'tied': tied, 'eligible': not note.get('grace', False), 'logical': '_logicalStaff' in note,
                    'step': step, 'effect': effect, 'gliss': gliss, 'continuous': continuous, 'note': note,
                })
            else:
                tones.append(_source_tone(note, start, end, step, effect, sound, controller))
        offset += page["totalBeats"]
    if source_rows:
        tones = _tied_tones(source_rows, ppq)
        del source_rows
    else:
        tones.sort(key=lambda tone: tone[0])
    active = [[] for _ in range(16)]
    pitched_channels = tuple(range(9)) + tuple(range(10, 16))
    channel_parts = {}
    pedal_controls = []
    pedal_offset = 0.
    for page in document['pages']:
        pedal_controls.extend(dict(c, tick=round((pedal_offset+c['beat'])*ppq))
                              for c in page.get('pedalControls', []))
        pedal_offset += page['totalBeats']
    has_pedal = bool(pedal_controls)
    pedal_controls.sort(key=lambda control: (control['tick'], control['value']))
    pedal_spans = defaultdict(list)
    held_parts = {}
    for control in pedal_controls:
        part = control['staffCount']
        if control['value']:
            held_parts[part] = control['tick']
        elif part in held_parts:
            pedal_spans[part].append((held_parts.pop(part), control['tick']))
    performed = []
    gated_written_end = 0
    slide_clock = SlideClock(tuple(events), ppq)
    lanes = dynamic_performance.timeline(document, slide_clock)
    for start, end, pitch, step, effect, gliss, attack, part, continuous, gate, silent, trill_upper, figure, emphasis in tones:
        if silent or (attack is not None and not _attack_reference(attack)):
            continue
        if continuous is not None:
            end = slide_clock.gated_end(start, end, continuous.get('gate', 1))
        elif (gate < 1 and not (step or gliss or effect.get('palmMute'))
              and effect.get('type') != 'dead'):
            gated_written_end = max(gated_written_end, end)
            end = slide_clock.gated_end(start, end, gate)
        # An explicit sfz/fp or an instrument-specific attack owns its own envelope.
        if emphasis and (attack is not None or effect or continuous is not None):
            emphasis = 0.
        if gliss is not None:
            performed.extend((a, b, midi, effect, attack if a == start else None, part, None,
                              emphasis if a == start else 0.) for a, b, midi in
                             white_key_gliss(start, end, pitch, gliss["targetMidi"]))
        elif step:
            # Gate each written stroke in elapsed time, never the full tremolo span.
            shorten = gate < 1 and not effect
            if shorten:
                gated_written_end = max(gated_written_end, end)
            for tick in range(start, end, step):
                stop = min(end, tick + step)
                if shorten:
                    stop = slide_clock.gated_end(tick, stop, gate)
                performed.append((tick, stop, pitch, effect, attack if tick == start else None, part, None,
                                  emphasis if tick == start else 0.))
        elif (trill_upper is not None or figure is not None) and continuous is None and not effect:
            pulses = (trill_performance.windows(start, end, pitch, trill_upper, slide_clock.timing)
                      if trill_upper is not None else
                      trill_performance.figure_windows(start, end, pitch, figure, slide_clock.timing))
            performed.extend((a, b, midi, effect, attack if a == start else None, part, None,
                              emphasis if a == start else 0.) for a, b, midi in pulses)
        else:
            performed.append((start, end, pitch, effect, attack, part, continuous, emphasis))
    del tones
    spread = []
    for tone in performed:
        # The ordinary empty effect needs neither validation nor a timing shift.
        effect = tone[3]
        if type(effect) is dict and not effect:
            spread.append(tone)
            continue
        start, end, pitch, effect, attack, part, continuous, emphasis = tone
        kind, _, rank = validate_guitar(effect)
        start += round(rank * min(ppq * .024, (end-start)/14))
        if kind == 'dead' or effect.get('palmMute'):
            # The APP applies TabEffect's gate to elapsed frames before
            # pitch curves, damper ownership and channel allocation.
            gated_written_end = max(gated_written_end, end)
            end = slide_clock.fractional_end(start, end, .12 if kind == 'dead' else .45)
        spread.append((start, end, pitch, effect, attack, part, continuous, emphasis))
    del performed
    shaped_channels = set()
    marked_channels = False
    spread.sort(key=lambda n: (n[0], n[2]))
    for start, end, pitch, effect, attack, owner, continuous, emphasis in spread:
        staff, part = owner
        lane = lanes.get(staff)
        if emphasis and sustain_levels and shape_emphasis:
            curve = _EmphasizedLane(lane, slide_clock, start, emphasis)
            shape = dynamic_performance.shape(curve, start, end, None)
            if shape is not None:
                marked_channels = True
                emphasis = 0.
        else:
            shape = dynamic_performance.shape(lane, start, end, attack) if lane and sustain_levels else None
        kind = effect.get("type", "none")
        delta = effect.get("semitones", 0)
        expressive = kind in ("slide", "bend", "bend_release", "whammy", "whammy_release", "pre_bend") or effect.get("vibrato", False) or attack is not None or continuous is not None
        # Bend and expression controls affect every sounding note on a channel.
        exclusive = expressive or shape is not None
        channel = None
        for candidate in pitched_channels:
            if has_pedal and channel_parts.get(candidate, part) != part:
                continue
            for stop, other, bent in active[candidate]:
                if stop > start and (exclusive or bent or other == pitch):
                    break
            else:
                channel = candidate
                break
        if channel is None:
            if marked_channels:
                raise _EmphasisPressure
            if lanes and sustain_levels:
                raise _ChannelPressure
            raise ValueError("MIDI channel capacity exceeded by overlapping voices/effects")
        if has_pedal:
            channel_parts[channel] = part
        active[channel] = [(stop, other, bent) for stop, other, bent in active[channel] if stop > start]
        release = end
        spans = pedal_spans.get(part)
        if spans:
            # Spans are ordered and disjoint per part. Pedal-down at the note
            # end does not sustain that note.
            prior = bisect_left(spans, (end,)) - 1
            if prior >= 0:
                release = max(end, spans[prior][1])
        active[channel].append((release, pitch, exclusive))
        velocity = 20 if kind == "dead" else 62 if kind in ("hammer_on", "pull_off", "tap") else 80
        if emphasis:
            velocity *= math.sqrt(1 + emphasis)
        if shape is None and lane is not None:
            velocity *= lane.gain(start)
        if attack is not None or shape is not None:
            if shape is None:
                reference = max(attack['gain'], attack['settledGain'])
                controls = _attack_controls(slide_clock, start, end, attack, reference)
            else:
                reference, controls = shape
            velocity *= reference
            for tick, expression in controls:
                events.append((tick, 2, bytes([0xB0 | channel, 11, expression])))
            shaped_channels.add(channel)
        elif expressive_document or channel in shaped_channels:
            shaped_channels.discard(channel)
            # Exclusive attack channels may be reused after their release.
            events.append((start, 2, bytes([0xB0 | channel, 11, 127])))
        if expressive:
            # RPN 0: +/-24 semitones, confined to this note's exclusive channel.
            bend_range, continuous_bends = (slide_clock.curve(start, end, continuous['sourceMidi'], pitch)
                                            if continuous is not None else (24, None))
            for controller, value in ((101, 0), (100, 0), (6, bend_range), (38, 0), (101, 127), (100, 127)):
                events.append((start, 1, bytes([0xB0 | channel, controller, value])))
            if continuous_bends is not None:
                for tick, bend in continuous_bends:
                    if tick < end:
                        events.append((tick, 2, bytes([0xE0 | channel, bend & 127, bend >> 7])))
            else:
                # TabEffect uses elapsed seconds for both bend progress and vibrato
                # phase. Sample on the same final clock as the preview renderer.
                seconds_at, tick_at, _ = slide_clock.timing
                begin = seconds_at(start)
                duration = seconds_at(end) - begin
                vibrato = effect.get("vibrato")
                count = max(2, min(256, max((end-start)//15,
                                           math.ceil(duration * 40) if vibrato else 0)))
                previous = None
                for i in range(count):
                    tick = round(tick_at(begin + duration * i / count))
                    if tick == previous or tick >= end:
                        continue
                    previous = tick
                    age = seconds_at(tick) - begin
                    t = age / max(.001, duration)
                    pitch_offset = guitar_pitch_offset(kind, delta, t)
                    if vibrato:
                        pitch_offset += .18*math.sin(age*math.pi*10)*min(1,t*8)
                    bend = max(0,min(16383,round(8192+pitch_offset/24*8192)))
                    events.append((tick, 2, bytes([0xE0 | channel, bend & 127, bend >> 7])))
            events.append((release, 1, bytes([0xE0 | channel, 0, 64])))
        velocity = max(1, round(min(127, velocity)))
        events.extend([(start, 3, bytes([0x90 | channel, pitch, velocity])),
                       (end, 0, bytes([0x80 | channel, pitch, 0]))])
    # Pedal is channel-wide too. Keep unrelated parts isolated and release before redepress.
    for part in sorted({c['staffCount'] for c in pedal_controls}):
        if part not in channel_parts.values():
            channel = next((c for c in range(16) if c != 9 and c not in channel_parts), None)
            if channel is None:
                if marked_channels:
                    raise _EmphasisPressure
                if lanes and sustain_levels:
                    raise _ChannelPressure
                raise ValueError('MIDI channel capacity exceeded by pedal parts')
            channel_parts[channel] = part
    for control in pedal_controls:
        for channel, part in channel_parts.items():
            if part == control['staffCount']:
                events.append((control['tick'], 1 if control['value'] == 0 else 2,
                               bytes([0xb0 | channel, 64, control['value']])))
    # The selected percussion address is fixed. Overlap cannot retain independent
    # attacks reliably on one MIDI channel/address, so require a routing decision.
    previous_end = -1
    percussion_expression = 127
    for start, end, address, velocity, attack, reference, owner in sorted(percussion, key=lambda value: value[:4]):
        if owner in lanes:
            velocity = max(1, round(min(127, velocity*lanes[owner].gain(start))))
        if start < previous_end:
            raise ValueError('Overlapping unpitched attacks require an explicit multi-address percussion routing policy')
        previous_end = end
        if attack is None:
            if percussion_expression != 127:
                events.append((start, 2, bytes([0xb9, 11, 127])))
                percussion_expression = 127
        else:
            for tick, percussion_expression in _attack_controls(slide_clock, start, end, attack, reference):
                events.append((tick, 2, bytes([0xb9, 11, percussion_expression])))
        events.extend([(start, 3, bytes([0x99, address, velocity])),
                       (end, 0, bytes([0x89, address, 0]))])
    events.sort(key=lambda x: (x[0], x[1]))
    return ppq, events, max(events[-1][0], round(offset * ppq), gated_written_end)


def white_key_gliss(start, end, source, target):
    """Hold two thirds, then play intervening white keys; target stays a written note."""
    direction = 1 if target > source else -1
    pitches = [midi for midi in range(source + direction, target, direction)
               if midi % 12 in (0, 2, 4, 5, 7, 9, 11)]
    if not pitches:
        return [(start, end, source)]
    hold = start + round((end-start)*2/3)
    result = [(start, hold, source)] if hold > start else []
    for index, midi in enumerate(pitches):
        a = hold + round((end-hold)*index/len(pitches))
        b = hold + round((end-hold)*(index+1)/len(pitches))
        if b > a:
            result.append((a, b, midi))
    return result


def write_midi(document, path, bpm=120, *, unpitched_preview=None):
    ppq, events, end_tick = performance_events(document, bpm, unpitched_preview=unpitched_preview)
    track = bytearray()
    last = 0
    for tick, _, message in events:
        track.extend(variable_length(tick - last))
        track.extend(message)
        last = tick
    # Rests and skipped voices still occupy performed score time.
    track.extend(variable_length(end_tick - last))
    track.extend(b"\xff\x2f\x00")
    Path(path).write_bytes(b"MThd" + struct.pack(">IHHH", 6, 0, 1, ppq) + b"MTrk" + struct.pack(">I", len(track)) + track)
