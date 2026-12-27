# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path
from tempfile import TemporaryDirectory

from sheet_music_recognition.boundary_ties import resolve_boundary_ties
from sheet_music_recognition.midi import performance_events
from sheet_music_recognition.musicxml import write_musicxml
from test_boundary_ties import document


def legacy():
    doc = document()
    for i, page in enumerate(doc['pages']):
        page['events'][0].update(tiedFromPrevious=bool(i), boundaryTies=0, measureIndex=0)
        page['score']['firstMeasureNumber'] = 12 + i
        page['score']['notes'][0].update(tiedFromPrevious=bool(i), measureIndex=0, staffCount=1,
                                         staffIndex=0, positionInMeasure=.1, articulations=2 if i else 0)
    return doc


class DetachedLegacyTiesTest(unittest.TestCase):
    def test_attacks_and_written_ties_follow_the_selected_section(self):
        for mode in ('adjacent', 'gap', 'restart', 'foreign'):
            with self.subTest(mode=mode), TemporaryDirectory() as tmp:
                doc = legacy()
                first, second = doc['pages']
                if mode == 'gap':
                    second['sourcePage'] = 3
                elif mode == 'restart':
                    second['score']['firstMeasureNumber'] = 1
                elif mode == 'foreign':
                    for p, letter in ((first, 'a'), (second, 'b')):
                        p['score']['clockContextSource'] = dict(origin=dict(documentSha256=letter*64))
                before = copy.deepcopy(doc)
                _, messages, _ = performance_events(doc)
                attacks = [tick for tick, _, msg in messages if msg[0] & 240 == 144 and msg[2]]
                self.assertEqual([0] if mode == 'adjacent' else [0, 1920], attacks)
                xml = Path(tmp)/'output.musicxml'
                write_musicxml(doc, xml)
                self.assertEqual(2 if mode == 'adjacent' else 0, len(ET.parse(xml).findall('.//tie')))
                self.assertEqual(before, doc)

    def test_local_short_predecessor_is_still_eligible(self):
        doc = legacy()
        page = doc['pages'][1]
        page['sourcePage'] = 3
        tail = page['events'][0]
        tail.update(sourceNoteIndex=1, startBeat=.0625, durationBeats=3.9375)
        page['events'].insert(0, dict(tail, startBeat=0, durationBeats=.0625, sourceNoteIndex=0,
                                      tiedFromPrevious=False))
        raw = page['score']['notes']
        raw.insert(0, dict(raw[0], positionInMeasure=.01, tiedFromPrevious=False))
        result = resolve_boundary_ties(doc)
        self.assertTrue(result['pages'][1]['events'][1]['tiedFromPrevious'])
        self.assertEqual(result, resolve_boundary_ties(result))

    def test_detachment_never_rewrites_another_raw_head(self):
        doc = legacy()
        page = doc['pages'][1]
        page.update(sourcePage=3)
        page['events'][0].update(startBeat=.08, durationBeats=3.92, sourceNoteIndex=4)
        result = resolve_boundary_ties(doc)['pages'][1]
        self.assertFalse(result['events'][0]['tiedFromPrevious'])
        self.assertTrue(result['score']['notes'][0]['tiedFromPrevious'])

    def test_unlocated_legacy_guide_does_not_lose_explicit_state(self):
        doc = legacy()
        for page in doc['pages']:
            del page['sourcePage']
            page['score']['firstMeasureNumber'] = 1
        self.assertEqual(doc, resolve_boundary_ties(doc))
