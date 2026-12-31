# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import tempfile
import unittest
from pathlib import Path
from xml.etree import ElementTree as ET

from sheet_music_recognition.musicxml import write_musicxml
from sheet_music_recognition.musicxml_notation import ticks


class RestVoiceTest(unittest.TestCase):
    def test_a_held_note_does_not_hide_the_other_voices_printed_rests(self):
        base = dict(measureIndex=0, staffIndex=0, staffCount=1)
        notes = [dict(base, positionInMeasure=.1, staffStep=step, stemDirection=stem, beamCount=stem,
                      pageY=.4 - stem * .08, clefBottomDiatonic=30, unbeamedDurationBeats=4 if not stem else 0)
                 for step, stem in [(1, 0), (8, 1)]]
        events = [dict(base, startBeat=0, durationBeats=d, midi=pitch, sourceNoteIndex=i)
                  for i, (d, pitch) in enumerate([(4, 65), (.5, 77)])]
        for mode in ('exact', 'short', 'duplicate', 'before'):
            columns = [(.03 if mode == 'before' else .24, 1), (.24 if mode == 'duplicate' else .47, 1.5),
                       (.85, .5 if mode == 'short' else 1)]
            rests = [dict(base, positionInMeasure=x, durationBeats=d, pageY=.3, pageHeight=.02)
                     for x, d in columns]
            page = dict(events=events, measureBeats=[4], score=dict(notes=notes, rests=rests))
            with self.subTest(mode=mode), tempfile.TemporaryDirectory() as folder:
                path = Path(folder) / 'out.musicxml'
                write_musicxml(dict(pages=[page]), path)
                visible = [int(n.findtext('duration')) for n in ET.parse(path).findall('part/measure/note[rest]')
                           if n.get('print-object') != 'no']
                self.assertEqual(visible, [ticks(1), ticks(1.5), ticks(1)] if mode == 'exact' else [])

    def test_matching_lower_attacks_require_their_own_bracketing_rests(self):
        base = dict(measureIndex=0, staffIndex=0, staffCount=1)
        notes, events = [], []
        for i in range(4):
            for stem in (1, -1):
                if stem < 0 and i in (0, 3):
                    continue
                events.append(dict(base, sourceNoteIndex=len(notes), startBeat=i * .5, durationBeats=.5,
                                   midi=76 if stem == 1 else 65))
                notes.append(dict(base, positionInMeasure=.1 + i * .2, staffStep=7 if stem == 1 else 1,
                                  stemDirection=stem, beamCount=1, pageY=.4 - stem * .04, clefBottomDiatonic=30))
        for exact in (True, False):
            rests = [dict(base, positionInMeasure=x, durationBeats=d, pageY=.45, pageHeight=.02)
                     for x, d in ((.1, .5), (.8, .5 if exact else .25))]
            page = dict(events=events, measureBeats=[2], score=dict(notes=notes, rests=rests))
            with self.subTest(exact=exact), tempfile.TemporaryDirectory() as folder:
                path = Path(folder) / 'out.musicxml'
                write_musicxml(dict(pages=[page]), path, meter=(2, 4))
                voices = [n.findtext('voice') for n in ET.parse(path).findall('part/measure/note[pitch]')]
                self.assertEqual(len(set(voices)), 2 if exact else 1)
