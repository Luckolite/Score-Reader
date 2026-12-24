# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import unittest

from sheet_music_recognition._musicxml_voice_evidence import displaced_second_voices
from sheet_music_recognition.musicxml_notation import ticks


class DisplacedSecondVoiceTest(unittest.TestCase):
    def test_require_a_moving_part_and_the_chord_on_its_own(self):
        for variant in ('moving', 'block', 'static', 'third', 'gap', 'cross', 'missing'):
            with self.subTest(variant=variant):
                notes, events, clocks = [], [], []
                for i in range(3):
                    high = 10 if variant == 'static' else 10 - i
                    for step in (0, 2 if variant == 'third' else 1, 4, high):
                        if i == 2 and step == high and variant != 'block':
                            continue
                        start = i * .5 + (.5 if variant == 'gap' and i == 2 else 0)
                        base = dict(measureIndex=0, staffIndex=0, staffCount=2)
                        events.append(dict(base, sourceNoteIndex=len(notes)))
                        notes.append(dict(base, positionInMeasure=.1 + i * .15, staffStep=step,
                                          stemDirection=1 if step in (0, high) else -1, beamCount=1,
                                          crossStaffBeam=variant == 'cross'))
                        clocks.append((ticks(start), ticks(.5), False))
                if variant == 'missing':
                    notes[0].pop('positionInMeasure')
                result = displaced_second_voices(dict(events=events), notes, clocks)
                expected = {i: -1 if i in (3, 7) else 1 for i in range(11)} if variant == 'moving' else {}
                self.assertEqual(expected, result)
