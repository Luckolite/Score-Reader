# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Tempo ownership at repeat jumps and contiguous bar boundaries."""
import unittest
from sheet_music_recognition.navigation import project_navigation
from test_unpitched_consumers import score, repeat


def tempo(bar, position, bpm):
    return dict(measureIndex=bar, positionInMeasure=position, bpm=bpm)


class VisitTempoTest(unittest.TestCase):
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
