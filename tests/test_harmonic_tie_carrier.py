# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Complete stopped harmonic heads can retain a single sustained sounding owner."""
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

from sheet_music_recognition.musicxml import write_musicxml
from sheet_music_recognition.midi import write_midi
from test_navigation_midi import note_intervals


def harmonic_pair(count=2):
    events, notes = [], []
    for i in range(count):
        common = dict(measureIndex=i, staffIndex=0, staffCount=1, tiedFromPrevious=i > 0)
        notes.append(dict(common, writtenAccidental=0, clefBottomDiatonic=30, staffStep=0, harmonicSemitones=24,
                          unbeamedDurationBeats=1, beamCount=0, positionInMeasure=.5))
        events.append(dict(common, midi=88, writtenMidi=64, harmonicTouchMidi=69, artificialHarmonicFourth=True,
                           sourceNoteIndex=i, startBeat=i, durationBeats=1, durationFallback=False))
    return dict(pages=[dict(measureBeats=[1]*count, totalBeats=count, score=dict(notes=notes), events=events)])


class HarmonicTieCarrierTest(unittest.TestCase):
    def export(self, doc):
        with tempfile.TemporaryDirectory() as folder:
            output = Path(folder) / 'score.musicxml'
            write_musicxml(doc, output)
            return ET.parse(output)

    def test_matching_heads_keep_visible_tied_and_hidden_sound_tie(self):
        doc = harmonic_pair()
        root = self.export(doc)
        carriers = root.findall('.//note[@print-object="no"]')
        self.assertEqual(['start','stop'], [n.find('tie').get('type') for n in carriers])
        self.assertEqual(['6','6'], [n.findtext('pitch/octave') for n in carriers])
        self.assertEqual([], root.findall('.//note[cue]/tie'))
        self.assertEqual(['start','stop'], [t.get('type') for t in root.findall('.//note[cue]/notations/tied')])
        with tempfile.TemporaryDirectory() as folder:
            out = Path(folder) / 'score.mid'
            write_midi(doc, out)
            self.assertEqual([(88,0,960)], note_intervals(out.read_bytes()))

    def test_middle_carrier_stops_before_its_new_start(self):
        root = self.export(harmonic_pair(3))
        self.assertEqual(['start','stop','start','stop'], [e.get('type') for e in root.findall('.//tie')])
        self.assertEqual(4, len(root.findall('.//tied')))

    def test_a_sounding_alias_with_no_written_touch_cannot_own_the_arc(self):
        doc = harmonic_pair()
        doc['pages'][0]['events'][0].pop('artificialHarmonicFourth')
        root = self.export(doc)
        self.assertEqual([], root.findall('.//tie'))

    def test_an_unproved_fragment_stays_rejected(self):
        doc = harmonic_pair()
        doc['pages'][0]['events'][1]['durationFallback'] = True
        with self.assertRaises(ValueError):
            self.export(doc)
