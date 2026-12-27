# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Tempo ownership at repeat jumps and contiguous bar boundaries."""
import copy
import unittest
from sheet_music_recognition.navigation import project_navigation
from test_unpitched_consumers import score, repeat


def tempo(bar, position, bpm):
    return dict(measureIndex=bar, positionInMeasure=position, bpm=bpm)


class VisitTempoTest(unittest.TestCase):
    def test_bar_end_precedes_next_downbeat_regardless_of_input_order(self):
        from sheet_music_recognition.dynamic_performance import _source_clock
        from sheet_music_recognition.midi import performance_events
        for beats in (1, 3, 4):
            for repeated in (False, True):
                with self.subTest(beats=beats, repeated=repeated):
                    changes = [tempo(1, 0, 150), tempo(0, 1, 90)]
                    doc = score(beats=(beats, 2), directions=repeat(2) if repeated else [], tempos=changes)
                    before = copy.deepcopy(doc)
                    ppq, events, _ = performance_events(doc)
                    for visit in range(2 if repeated else 1):
                        at = (beats + visit * (beats + 2)) * ppq
                        rates = [round(60000000 / int.from_bytes(raw[3:], 'big'))
                                 for tick, _, raw in events
                                 if tick == at and raw.startswith(bytes([255, 81, 3]))]
                        self.assertEqual([90, 150], rates)
                    clock = _source_clock(doc['pages'], 120, False)
                    self.assertAlmostEqual(.4, clock.seconds(beats+1, False) - clock.seconds(beats, False))
                    self.assertEqual(before, doc)

    def test_equal_owner_keeps_the_printed_record_order(self):
        from sheet_music_recognition.source_tempo_clock import timed_changes
        changes = [tempo(1, 0, 150), tempo(0, 1, 90), tempo(1, 0, 75)]
        doc = score(beats=(4, 4), tempos=changes)
        self.assertEqual([90, 150, 75], [t['bpm'] for t, _ in timed_changes(doc['pages'][0])])

    def test_backward_jump_restores_incoming_clock_in_source_order(self):
        changes = [tempo(1, .5, 45), tempo(0, 0, 65), tempo(0, 0, 80),
                   tempo(0, 1, 90), tempo(1, 0, 110), tempo(1, 1, 30)]
        doc = score(beats=(4, 4), directions=repeat(2), tempos=changes)
        output = project_navigation(doc)['pages'][0]['score']['tempoChanges']
        expected = []
        for start in (0, 2):
            expected.extend([tempo(start, 0, 80), tempo(start + 1, 0, 90),
                             tempo(start + 1, 0, 110), tempo(start + 1, .5, 45)])
        self.assertEqual(expected, output)

    def test_no_prior_tempo_restores_supplied_clock(self):
        doc = score(beats=(4,), directions=repeat(1), tempos=[tempo(0, .5, 65)])
        output = project_navigation(doc, 105)['pages'][0]['score']['tempoChanges']
        self.assertEqual([tempo(0, 0, 105), tempo(0, .5, 65),
                          tempo(1, 0, 105), tempo(1, .5, 65)], output)
