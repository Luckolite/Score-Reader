# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import tempfile
import unittest
from pathlib import Path
from xml.etree import ElementTree as ET

from sheet_music_recognition._musicxml_voice_evidence import shared_head_voices
from sheet_music_recognition.musicxml import write_musicxml
from sheet_music_recognition.musicxml_notation import ticks


class OpposedTripletsTest(unittest.TestCase):
    def setUp(self):
        notes, events = [], []
        self.page = dict(events=events, measureBeats=[3], score=dict(notes=notes))
        for i in range(9):
            for stem in ((-1,) if i < 3 else (1, -1)):
                base = dict(measureIndex=0, staffIndex=0, staffCount=1)
                events.append(dict(base, sourceNoteIndex=len(notes), midi=71, startBeat=i/3, durationBeats=1/3))
                notes.append(dict(base, positionInMeasure=.1 + .09*i, pageY=.45,
                                  staffStep=4, stemDirection=stem, clefBottomDiatonic=30,
                                  beamCount=1, tupletDivisor=3, tupletNormalNotes=2,
                                  unbeamedDurationBeats=0))

    def sides(self):
        clocks = [(ticks(e['startBeat']), ticks(e['durationBeats']), False) for e in self.page['events']]
        return shared_head_voices(self.page, self.page['score']['notes'], clocks, [0, 3])

    def test_entrance_preserves_opposing_stems(self):
        self.assertEqual(len(self.sides()), 15)
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / 'score.musicxml'
            write_musicxml(dict(pages=[self.page]), path)
            rows = ET.parse(path).findall('part/measure/note[pitch]')
            self.assertEqual(len(rows), 15)
            self.assertFalse(any(n.find('chord') is not None for n in rows))
            self.assertEqual({n.findtext('voice') for n in rows}, {'1', '2'})

    def test_incomplete_pairs_and_wrong_ratio_rejected(self):
        notes = self.page['score']['notes']
        for key, invalid in (('tupletNormalNotes', 1), ('stemDirection', 1), ('beamCount', 2)):
            old = notes[-1][key]
            notes[-1][key] = invalid
            self.assertEqual(self.sides(), {})
            notes[-1][key] = old
