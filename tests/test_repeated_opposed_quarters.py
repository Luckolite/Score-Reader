# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import unittest

from sheet_music_recognition._musicxml_voice_evidence import repeated_opposed_quarters
from sheet_music_recognition.musicxml_notation import DIVISIONS


class OpposedQuarterTest(unittest.TestCase):
    def setUp(self):
        self.notes, self.clocks, events = [], [], []
        for beat in range(4):
            for step in (-4, 3, 6, 9):
                index = len(self.notes)
                events.append(dict(measureIndex=0, staffCount=2, staffIndex=1, sourceNoteIndex=index))
                self.notes.append(dict(measureIndex=0, staffCount=2, staffIndex=1, staffStep=step,
                                       stemDirection=-1 if step <= 3 else 1,
                                       positionInMeasure=.1 + beat * .23 + index % 4 * .002))
                self.clocks.append((beat * DIVISIONS, DIVISIONS, False))
        self.page = dict(events=events, measureBeats=[4])

    def sides(self):
        return repeated_opposed_quarters(self.page, self.notes, self.clocks)

    def test_two_printed_chords_retain_stems(self):
        self.assertEqual([self.sides()[i] for i in range(16)], [1, 1, -1, -1] * 4)
        self.notes[0]['staffStep'] = 7
        self.assertFalse(self.sides())

    def test_ambiguous_or_broken_attacks_stay_unchanged(self):
        for key, value in [('positionInMeasure', .8), ('stemDirection', 0), ('tupletDivisor', 3),
                           ('crossStaffBeam', True), ('tiedFromPrevious', True)]:
            saved = self.notes[3].copy()
            self.notes[3][key] = value
            self.assertFalse(self.sides(), key)
            self.notes[3] = saved
        self.clocks[6] = (DIVISIONS, DIVISIONS // 2, False)
        self.assertFalse(self.sides())
