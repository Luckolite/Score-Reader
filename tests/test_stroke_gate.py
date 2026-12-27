# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
import unittest

from sheet_music_recognition.midi import performance_events
from test_expressive_performance import document, expression, fermata


def marked(flags, marks=()):
    doc = document(marks)
    page = doc['pages'][0]
    page['events'][0].update(measureIndex=0, tremoloBeats=.5)
    page['events'][1]['measureIndex'] = 0
    page['score']['notes'][0]['articulations'] = (1 << 16) | flags
    return doc


def taps(doc):
    before = copy.deepcopy(doc)
    _, messages, end = performance_events(doc)
    assert before == doc
    return ([tick for tick, _, msg in messages if msg[0] & 240 == 144 and msg[1] == 69 and msg[2]],
            [tick for tick, _, msg in messages if msg[0] & 240 == 128 and msg[1] == 69],
            [msg[2] for _, _, msg in messages if msg[0] & 240 == 144 and msg[1] == 69 and msg[2]], end)


class StrokeGateTest(unittest.TestCase):
    def test_subdivide_before_articulation(self):
        for flags, gate in ((0, 240), (8, 240), (4, 120), (12, 180), (16, 67)):
            with self.subTest(flags=flags):
                on, off, velocity, end = taps(marked(flags | 1))
                self.assertEqual([0, 240, 480, 720], on)
                self.assertEqual([a + gate for a in on], off)
                self.assertGreater(velocity[0], 80)
                self.assertEqual([80] * 3, velocity[1:])
                self.assertEqual(1920, end)

    def test_projected_curve_gates_elapsed_pulses_without_duplicate_accents(self):
        marks = [expression('RITARDANDO', 0, 4)]
        on, off, velocities, end = taps(marked(6, marks))
        original, full, _, extent = taps(marked(0, marks))
        self.assertEqual((original, extent), (on, end))
        self.assertEqual([80] * 3, velocities[1:])
        self.assertGreater(velocities[0], 80)
        for a, b, c in zip(on, off, full):
            self.assertAlmostEqual(b - a, (c - a)/2, delta=1)

    def test_only_held_stroke_escapes_shortening(self):
        on, off, _, _ = taps(marked(4, [fermata()]))
        self.assertEqual([0, 240, 480, 720], on)
        self.assertEqual([120, 360, 600, 1920], off)

    def test_no_articulation_borrowed_from_other_head(self):
        doc = marked(6)
        doc['pages'][0]['events'][0]['sourceNoteIndex'] = 9
        self.assertEqual(taps(marked(0)), taps(doc))

    def test_mid_tremolo_segno_has_no_second_written_attack(self):
        for marks in ([], [expression('RITARDANDO', 0, 4)]):
            doc = marked(1, marks)
            doc['pages'][0]['score']['playbackDirections'] = [
                dict(measureBoundary=0, kind=0, details=dict(eventId='segno', quarterBeatOffset=.5)),
                dict(measureBoundary=1, kind=8)]
            _, _, velocities, _ = taps(doc)
            self.assertGreater(velocities[0], 80)
            self.assertEqual([80] * 6, velocities[1:])

    def test_alternating_tremolo_attacks_once_and_keeps_the_fermata(self):
        from test_paired_tremolo import document as paired
        doc = paired(chord=False, hold=True)
        for note in doc['pages'][0]['score']['notes']:
            note['articulations'] = 5
        _, messages, _ = performance_events(doc)
        velocities = [msg[2] for _, _, msg in messages if msg[0] & 240 == 144 and msg[2]]
        stops = [t for t, _, msg in messages if msg[0] & 240 == 128]
        self.assertGreater(velocities[0], 80)
        self.assertEqual([80] * 5, velocities[1:])
        self.assertEqual([40, 120, 200, 280, 360, 960], stops)
