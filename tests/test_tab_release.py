# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Tab releases are elapsed-time gates before bends or damper assignment."""
import unittest
from sheet_music_recognition.midi import performance_events
from test_midi_articulation_gate import document


def render(effect, flags=0, *, slowdown=False, down=None, attack=False):
    source = document(flags)
    page = source['pages'][0]
    page['events'][0].update(guitarEffect=effect, durationBeats=2)
    if attack:
        page['events'][0]['performanceAttack'] = dict(gain=1., settledGain=.5, seconds=1.)
    if slowdown:
        page['score']['tempoChanges'] = [dict(measureIndex=0, positionInMeasure=.25, bpm=60)]
    if down is not None:
        page['pedalControls'] = [dict(beat=down, staffCount=1, value=127),
                                 dict(beat=3., staffCount=1, value=0)]
    _, events, end = performance_events(source)
    assert end == 1920
    return events


def off(messages):
    return [t for t, _, raw in messages if raw[0] & 240 == 128]


class TabReleaseTest(unittest.TestCase):
    def test_dead_and_palm_mute_follow_elapsed_seconds(self):
        # First half second at 120 then one second at 60.
        self.assertEqual([173], off(render(dict(type='dead'), slowdown=True)))
        self.assertEqual([564], off(render(dict(type='none', palmMute=True), slowdown=True)))

    def test_printed_short_gate_applies_unless_tab_supplies_its_own(self):
        self.assertEqual([480], off(render(dict(type='hammer_on'), 4)))
        self.assertEqual([432], off(render(dict(type='hammer_on', palmMute=True), 4)))

    def test_pedal_only_claims_a_still_sounding_bend(self):
        for down, reset in ((.5, 1440), (.9, 432), (1., 432), (None, 432)):
            with self.subTest(down=down):
                events = render(dict(type='bend', semitones=2., palmMute=True), down=down)
                self.assertEqual([432], off(events))
                self.assertEqual(reset, max(t for t, _, raw in events if raw[0] & 240 == 224))

    def test_gesture_envelope_stops_before_key_up(self):
        events = render(dict(type='dead'), attack=True)
        self.assertEqual([115], off(events))
        controls = [t for t, _, raw in events if raw[0] & 240 == 176 and raw[1] == 11]
        self.assertTrue(controls and max(controls) < 115)

    def test_damped_note_releases_its_channel_before_the_written_end(self):
        source = document(0)
        page = source['pages'][0]
        page['events'] = [dict(page['events'][0], startBeat=i / 8, guitarEffect=dict(type='dead'),
                               durationBeats=1.) for i in range(18)]
        _, events, _ = performance_events(source)
        self.assertEqual({0}, {m[0] & 15 for _, _, m in events if m[0] & 240 == 144})
