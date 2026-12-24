# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import unittest

from sheet_music_recognition._musicxml_voice_evidence import beamed_upper_line
from sheet_music_recognition.musicxml_notation import ticks


class BeamedUpperLineTest(unittest.TestCase):
    def test_require_a_connected_melody_and_two_complete_lines(self):
        for mode in ('split', 'unlinked', 'chord', 'gap', 'tie', 'cross', 'short'):
            with self.subTest(mode=mode):
                events, notes, clocks = [], [], []
                for i in range(4):
                    for step in ((9,) if i == 1 else (0, 1, 4, 9)):
                        head = dict(measureIndex=0, staffIndex=0, staffCount=2)
                        events.append(dict(head, sourceNoteIndex=len(notes)))
                        duration = 1 if i == 0 and step < 9 else .5
                        notes.append(dict(head, staffStep=step, positionInMeasure=.1 + i * .2,
                                          stemDirection=1 if step in (0, 9) else -1,
                                          beamCount=int(duration == .5)))
                        clocks.append((ticks(i * .5), ticks(duration), False))
                rails = [([[3], [4]], [1], [])]
                if mode == 'unlinked':
                    rails.clear()
                if mode == 'chord':
                    rails = [([[2, 3], [4]], [1], [])]
                if mode == 'gap':
                    clocks[4] = (ticks(.6), ticks(.4), False)
                if mode == 'tie':
                    notes[1]['tiedFromPrevious'] = True
                if mode == 'cross':
                    notes[1]['crossStaffBeam'] = True
                if mode == 'short':
                    clocks[-1] = (ticks(1.5), ticks(.25), False)
                sides = beamed_upper_line(dict(events=events), notes, clocks, rails, [0, 2])
                expected = {i: -1 if i in (3, 4, 8, 12) else 1 for i in range(13)}
                self.assertEqual(expected if mode == 'split' else {}, sides)
