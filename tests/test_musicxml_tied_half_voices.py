# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Coincident bass half notes with independent stem directions."""
import tempfile
import unittest
from pathlib import Path
from xml.etree import ElementTree as ET

from sheet_music_recognition.musicxml import write_musicxml


def export(complete):
    notes, events = [], []
    for bar in (0, 1):
        for step, midi in [(-2, 40), (5, 52), (7, 55), (10, 60)]:
            common = dict(measureIndex=bar, staffIndex=1, staffCount=2,
                          tiedFromPrevious=bar == 1 and (complete or step != 10))
            events.append(dict(common, sourceNoteIndex=len(notes), midi=midi, startBeat=bar * 2, durationBeats=2))
            notes.append(dict(common, staffStep=step, stemDirection=1 if step > 5 else -1,
                              positionInMeasure=.3, pageY=.8 - step * .01, clefBottomDiatonic=18,
                              beamCount=0, unbeamedDurationBeats=2))
    page = dict(events=events, measureBeats=[2, 2], score=dict(notes=notes, rests=[]))
    with tempfile.TemporaryDirectory() as folder:
        path = Path(folder) / 'held.musicxml'
        write_musicxml(dict(pages=[page]), path, meter=(2, 4))
        return ET.parse(path).findall('part/measure/note[pitch]')


class TiedHalfVoicesTest(unittest.TestCase):
    def test_incomplete_event_cannot_prove_a_voice_pair(self):
        from sheet_music_recognition._musicxml_voice_evidence import tied_half_voices
        self.assertEqual({}, tied_half_voices({'events': [{'staffIndex': 1}]}, [], []))

    def test_tied_half_notes_keep_opposing_stems(self):
        notes = export(True)
        self.assertEqual(8, len(notes))
        self.assertEqual(2, len({n.findtext('voice') for n in notes}))
        self.assertEqual(2, len({(n.findtext('voice'), n.findtext('stem')) for n in notes}))
        self.assertEqual({'up', 'down'}, {n.findtext('stem') for n in notes})
        self.assertTrue(all(n.find('tie') is not None for n in notes))

    def test_partial_tie_cannot_force_another_voice(self):
        notes = export(False)
        self.assertEqual(8, len(notes))
        self.assertEqual(1, len({n.findtext('voice') for n in notes}))
