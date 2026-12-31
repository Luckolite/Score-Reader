# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import tempfile
import unittest
from pathlib import Path
from xml.etree import ElementTree as ET

from sheet_music_recognition.musicxml import write_musicxml


class AccompaniedMelodyTest(unittest.TestCase):
    def test_sustained_line_does_not_merge_when_rhythm_converges(self):
        for incomplete in (False, True):
            notes, events = [], []
            page = dict(events=events, measureBeats=[2], score=dict(notes=notes))
            for i in range(4):
                for stem in (-1, 1):
                    if i == 1 and (stem == 1 or incomplete):
                        continue
                    duration = 1 if i == 0 and stem == 1 else .5
                    base = dict(measureIndex=0, staffIndex=0, staffCount=1)
                    events.append(dict(base, sourceNoteIndex=len(notes), midi=77 if stem == 1 else 67,
                                       startBeat=i * .5, durationBeats=duration))
                    notes.append(dict(base, positionInMeasure=.1 + i * .2, pageY=.4 - stem * .03,
                                      staffStep=8 if stem == 1 else 2, stemDirection=stem, clefBottomDiatonic=30,
                                      beamCount=int(duration == .5), unbeamedDurationBeats=int(duration)))
            with tempfile.TemporaryDirectory() as folder:
                path = Path(folder) / 'score.musicxml'
                write_musicxml(dict(pages=[page]), path, meter=(2, 4))
                result = ET.parse(path).findall('part/measure/note')
                self.assertEqual(any(n.find('chord') is not None for n in result), incomplete)
                if not incomplete:
                    self.assertEqual([n.findtext('voice') for n in result], ['1'] * 3 + ['2'] * 4)

    def test_invalid_rest_cannot_certify_a_voice(self):
        from sheet_music_recognition._musicxml_voice_evidence import accompanied_melody
        from sheet_music_recognition.musicxml_notation import ticks
        notes = [dict(staffCount=1, measureIndex=0, stemDirection=s) for s in (1, -1, -1, -1)]
        events = [dict(staffCount=1, measureIndex=0, sourceNoteIndex=i) for i in range(4)]
        page = dict(events=events, score=dict(notes=notes))
        clocks = [(ticks(t), ticks(d), False) for t, d in ((0, 3), (0, 1), (1, 1), (2, 1))]
        self.assertEqual(len(accompanied_melody(page, notes, clocks, [0, 3])), 4)
        for bad in (None, float('nan'), -1, '0', True):
            page['score']['rests'] = [dict(staffCount=1, measureIndex=0, durationBeats=bad)]
            self.assertFalse(accompanied_melody(page, notes, clocks, [0, 3]))

    def test_upper_return_during_a_sustained_bass_needs_exact_rest(self):
        from sheet_music_recognition._musicxml_voice_evidence import accompanied_melody
        from sheet_music_recognition.musicxml_notation import ticks
        notes = [dict(staffCount=1, measureIndex=0, stemDirection=s) for s in (1, -1, -1, -1, 1)]
        events = [dict(staffCount=1, measureIndex=0, sourceNoteIndex=i) for i in range(5)]
        clocks = [(ticks(t), ticks(d), False) for t, d in ((0, 1), (0, .5), (.5, .5), (1, 2), (2, 1))]
        page = dict(events=events, score=dict(notes=notes))
        for length in (.5, 1, 1.5):
            page['score']['rests'] = [dict(staffCount=1, measureIndex=0, durationBeats=length)]
            sides = accompanied_melody(page, notes, clocks, [0, 3])
            self.assertEqual({0: -1, 1: 1, 2: 1, 3: 1, 4: -1} if length == 1 else {}, sides)
