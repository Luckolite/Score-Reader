# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Retain the physical touch and the stopped head across a proved page tie."""
import copy
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET

from sheet_music_recognition.boundary_ties import resolve_boundary_ties
from sheet_music_recognition.midi import write_midi
from sheet_music_recognition.musicxml import write_musicxml
from test_harmonic_tie_carrier import harmonic_pair
from test_navigation_midi import note_intervals


def example():
    first = harmonic_pair(1)['pages'][0]
    last = harmonic_pair(3)['pages'][0]
    first['sourcePage'] = 1
    last['sourcePage'] = 2
    first['events'][0].update(boundaryTies=4, boundaryPitch=30, boundaryAccidental=0)
    last['events'][0].update(boundaryTies=1, boundaryPitch=30, boundaryAccidental=2)
    last['score']['keyChanges'] = [dict(measureIndex=0, fifths=-4)]
    for i, (head, event) in enumerate(zip(last['score']['notes'], last['events'])):
        head.update(writtenAccidental=2, tiedFromPrevious=i == 1)
        event.update(midi=87, writtenMidi=63, harmonicTouchMidi=68, tiedFromPrevious=i == 1)
    return dict(pages=[first, last], initialKeyFifths=0)


class PageHarmonicTieTest(unittest.TestCase):
    def test_transition_carries_the_complete_shape_but_not_the_new_attack(self):
        doc = example()
        old = copy.deepcopy(doc)
        joined = resolve_boundary_ties(doc)
        self.assertEqual(old, doc)
        self.assertEqual(joined, resolve_boundary_ties(joined))
        self.assertEqual([(64,69,88),(64,69,88),(63,68,87)], [
            (n['writtenMidi'],n['harmonicTouchMidi'],n['midi']) for n in joined['pages'][1]['events']])
        self.assertEqual([0,0,2], [n['writtenAccidental'] for n in joined['pages'][1]['score']['notes']])

    def test_xml_and_midi_agree_on_the_unbroken_hold(self):
        with tempfile.TemporaryDirectory() as directory:
            midi = Path(directory)/'test.mid'
            xml = Path(directory)/'test.musicxml'
            write_midi(example(), midi)
            self.assertEqual([(88,0,1440),(87,1440,1920)], note_intervals(midi.read_bytes()))
            write_musicxml(example(), xml)
            root = ET.parse(xml)
            self.assertEqual(4, len(root.findall('.//tie')))
            self.assertEqual(4, len(root.findall('.//tied')))

    def test_a_printed_touch_or_inconsistent_role_vetoes_the_join(self):
        for update in (dict(printedHarmonicTouchAccidental=-1), dict(harmonicTouchMidi=67),
                       dict(openStringMidi=60), dict(artificialHarmonicFourth=False)):
            with self.subTest(update=update):
                doc = example()
                doc['pages'][1]['events'][0].update(update)
                self.assertEqual(doc, resolve_boundary_ties(doc))

    def test_source_disagreement_cannot_be_repaired_by_event_pitch_alone(self):
        for update in (dict(harmonicSemitones=28), dict(staffStep=2), dict(writtenAccidental=-1)):
            doc = example()
            doc['pages'][1]['score']['notes'][0].update(update)
            self.assertEqual(doc, resolve_boundary_ties(doc))

    def test_unproved_touch_after_the_boundary_blocks_only_further_transfer(self):
        for update in (dict(printedHarmonicTouchAccidental=-1), dict(harmonicTouchMidi=67),
                       dict(durationFallback=True), dict(sourceNoteIndex=2)):
            doc = example()
            doc['pages'][1]['events'][1].update(update)
            out = resolve_boundary_ties(doc)['pages'][1]['events']
            self.assertEqual([88,87,87], [event['midi'] for event in out])
            self.assertEqual(doc['pages'][1]['events'][1], out[1])

    def test_duplicate_claim_on_the_boundary_head_blocks_the_join(self):
        doc = example()
        doc['pages'][1]['events'][1]['sourceNoteIndex'] = 0
        self.assertEqual(copy.deepcopy(doc), resolve_boundary_ties(doc))

    def test_mismatched_release_record_cannot_seed_the_change(self):
        for update in (dict(sourceNoteIndex=3), dict(artificialHarmonicThird=True),
                       dict(clefInferred=True), dict(harmonicTouchMidi=68)):
            doc = example()
            doc['pages'][0]['events'][0].update(update)
            self.assertEqual(doc, resolve_boundary_ties(doc))
