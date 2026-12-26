# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

from sheet_music_recognition.boundary_ties import resolve_boundary_ties
from sheet_music_recognition.midi import write_midi
from sheet_music_recognition.musicxml import write_musicxml
from test_boundary_ties import document
from test_navigation_midi import note_intervals


class RevalidatePageTiesTest(unittest.TestCase):
    def test_prejoined_page_selection_requires_the_original_owner(self):
        for reason in ('gap', 'restart', 'missing-shoulder'):
            with self.subTest(reason=reason), tempfile.TemporaryDirectory() as directory:
                doc = resolve_boundary_ties(document())
                first, second = doc['pages']
                if reason == 'gap':
                    second['sourcePage'] = 3
                elif reason == 'restart':
                    first['score']['firstMeasureNumber'] = second['score']['firstMeasureNumber'] = 1
                else:
                    first['events'][0]['boundaryTies'] = 0
                original = copy.deepcopy(doc)
                detached = resolve_boundary_ties(doc)
                self.assertEqual(doc, original)
                self.assertFalse(detached['pages'][1]['events'][0]['tiedFromPrevious'])
                self.assertFalse(detached['pages'][1]['score']['notes'][0]['tiedFromPrevious'])
                midi, xml = Path(directory) / 'test.mid', Path(directory) / 'test.musicxml'
                write_midi(doc, midi)
                write_musicxml(doc, xml)
                self.assertEqual([(60, 0, 1920), (60, 1920, 3840)], note_intervals(midi.read_bytes()))
                self.assertEqual([], ET.parse(xml).findall('.//tie'))

    def test_detached_head_keeps_pitch_and_internal_ties(self):
        doc = document()
        doc['pages'][0]['events'][0]['midi'] = 61
        joined = resolve_boundary_ties(doc)
        page = joined['pages'][1]
        page['sourcePage'] = 3
        page['events'][0]['durationBeats'] = 2
        page['events'].append(dict(page['events'][0], sourceNoteIndex=1, startBeat=2, boundaryTies=0))
        page['score']['notes'].append(dict(page['score']['notes'][0]))
        after = resolve_boundary_ties(joined)['pages'][1]
        self.assertEqual([(61, False), (61, True)], [(e['midi'], e['tiedFromPrevious']) for e in after['events']])
        self.assertEqual(1, after['score']['notes'][0]['writtenAccidental'])

    def test_first_slice_page_has_no_owner_and_later_continuations_survive(self):
        doc = document()
        doc['pages'][0]['events'][0]['midi'] = 61
        doc['pages'][1]['events'][0]['boundaryTies'] = 10
        doc['pages'].append(dict(copy.deepcopy(doc['pages'][1]), sourcePage=3))
        sliced = dict(pages=resolve_boundary_ties(doc)['pages'][1:])
        resolved = resolve_boundary_ties(sliced)
        self.assertEqual([False, True], [p['events'][0]['tiedFromPrevious'] for p in resolved['pages']])
        self.assertEqual([False, True], [p['score']['notes'][0]['tiedFromPrevious'] for p in resolved['pages']])
        self.assertEqual([61, 61], [p['events'][0]['midi'] for p in resolved['pages']])
        self.assertEqual(resolved, resolve_boundary_ties(resolved))

    def test_edited_times_after_join_reject_stale_ties_within_midi_tolerance(self):
        for page, field, value in ((0, 'durationBeats', 3.92), (1, 'startBeat', .08)):
            with self.subTest(field=field), tempfile.TemporaryDirectory() as directory:
                doc = resolve_boundary_ties(document())
                doc['pages'][page]['events'][0][field] = value
                if page == 1:
                    doc['pages'][1]['events'][0]['durationBeats'] = 3.92
                self.assertFalse(resolve_boundary_ties(doc)['pages'][1]['events'][0]['tiedFromPrevious'])
                midi = Path(directory) / 'test.mid'
                write_midi(doc, midi)
                self.assertEqual(2, len(note_intervals(midi.read_bytes())))

    def test_detached_harmonic_preserves_both_written_and_sounding_pitch(self):
        doc = document()
        doc['pages'][0]['events'][0].update(midi=85, writtenMidi=61, boundaryAccidental=1)
        doc['pages'][1]['events'][0].update(midi=84, writtenMidi=60)
        page = resolve_boundary_ties(doc)['pages'][1]
        after = resolve_boundary_ties(dict(pages=[page]))['pages'][0]
        self.assertEqual((61, 85), (after['events'][0]['writtenMidi'], after['events'][0]['midi']))
        self.assertFalse(after['events'][0]['tiedFromPrevious'])
