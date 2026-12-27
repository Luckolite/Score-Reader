# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
import unittest

from sheet_music_recognition.midi import performance_events
from sheet_music_recognition.trill_performance import bind, figure_windows
from test_midi_articulation_gate import document
from test_part_pitch import page
from test_trill_alterations import sample


def marked(flags, tied=False):
    doc = document(flags, tied)
    for i, event in enumerate(doc['pages'][0]['events']):
        event['midi'] = 64
        doc['pages'][0]['score']['notes'][i].update(
            clefBottomDiatonic=30, staffStep=0, writtenAccidental=2, positionInMeasure=i/4)
    return doc


def notes(doc):
    _, messages, _ = performance_events(doc)
    return ([(t, msg[1]) for t, _, msg in messages if msg[0] & 240 == 144 and msg[2]],
            [t for t, _, msg in messages if msg[0] & 240 == 128])


class TurnPerformanceTest(unittest.TestCase):
    def test_native_order_qualifiers_and_held_release(self):
        for flag, expected in ((64, [65, 64, 62, 64]), (320, [64, 65, 64, 62, 64]),
                               (96, [62, 64, 65, 64]), (352, [64, 62, 64, 65, 64]),
                               (128, [64, 65, 64]), (384, [64, 65, 64, 65, 64]),
                               (160, [64, 62, 64])):
            with self.subTest(flag=flag):
                doc = marked(flag, True)
                original = copy.deepcopy(doc)
                attacks, releases = notes(doc)
                self.assertEqual(expected, [p for t, p in attacks])
                self.assertEqual([t for t, p in attacks[1:]] + [960], releases)
                self.assertEqual(480 if flag in (320, 352) else 67 if flag in (64, 96) else 53,
                                 attacks[1][0])
                self.assertEqual(doc, original)

    def test_both_printed_neighbors_override_signature(self):
        doc = marked(64)
        doc['initialKeyFifths'] = 1
        self.assertEqual([66, 64, 62, 64], [p for t, p in notes(doc)[0]])
        doc['pages'][0]['score']['notes'][0]['articulations'] |= (2 << 9) | (1 << 11)
        self.assertEqual([65, 64, 61, 64], [p for t, p in notes(doc)[0]])

    def test_earlier_sign_requires_unique_staff_ownership(self):
        doc = sample()
        second = doc['pages'][1]
        second['score']['notes'][1]['articulations'] = 128
        self.assertEqual(2, bind(doc)['pages'][1]['events'][1]['_writtenFigure'][2])
        second['events'][0]['staffIndex'] = 1
        self.assertEqual(1, bind(doc)['pages'][1]['events'][1]['_writtenFigure'][2])

    def test_part_interval_shifts_whole_pattern(self):
        src = page('Clarinet in Bb')
        src['score']['notes'][0]['articulations'] = 64
        self.assertEqual([63, 62, 60, 62], [p for t, p in notes(dict(pages=[src]))[0] if t < 480])

    def test_stale_or_unresolved_mark_cannot_supply_an_interval(self):
        for change in (dict(sourceNoteIndex=3), dict(clefInferred=True), dict(midi=69)):
            doc = marked(64)
            doc['pages'][0]['events'][0].update(change, _writtenFigure=(64, False, 1, -2))
            self.assertEqual([(0, change.get('midi', 64))], notes(doc)[0])

    def test_too_few_ticks_or_out_of_range_keeps_one_principal(self):
        for pitch, end in ((64, 4), (127, 80), (0, 80)):
            self.assertEqual([(0, end, pitch)],
                             list(figure_windows(0, end, pitch, (64, True, 1, -2), None)))
