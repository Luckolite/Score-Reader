# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import MagicMock, Mock, patch
import xml.etree.ElementTree as ET

from PIL import Image
from sheet_music_recognition.document import interpret_document
from sheet_music_recognition.musicxml import write_musicxml
from sheet_music_recognition.printed_tab_capo import apply_capo
from sheet_music_recognition.trill_performance import bind
from test_boundary_ties import document
from test_printed_tab_capo import page as tab_page


def example(second_page=2):
    doc = document()
    first, second = doc['pages']
    for page in (first, second):
        page['events'][0].update(boundaryTies=0, measureIndex=0)
        page['score'].update(measures=[{}], keyChanges=[], meterChanges=[])
    first['score'].update(keyChanges=[dict(measureIndex=1, fifths=-2)],
                          meterChanges=[dict(measureIndex=1, numerator=6, denominator=8)])
    second.update(totalBeats=3, measureBeats=[3], sourcePage=second_page)
    second['events'][0].update(midi=70, durationBeats=3)
    return doc


def export(doc):
    original = copy.deepcopy(doc)
    with tempfile.TemporaryDirectory() as folder:
        path = Path(folder) / 'signature.musicxml'
        write_musicxml(doc, path)
        bars = ET.parse(path).findall('part/measure')
    if doc != original:
        raise AssertionError('Mutated source signature data')
    return bars


class BoundarySignatureContextTest(unittest.TestCase):
    def test_courtesies_do_not_cross_numbered_restarts_or_empty_pages(self):
        for first in (1, 4, 9, 10, 0):
            doc = example()
            before, after = doc['pages']
            before['score']['firstMeasureNumber'] = 9
            after['score']['firstMeasureNumber'] = first
            _, bar = export(doc)
            if first in (1, 4):
                self.assertIsNone(bar.find('attributes/key'))
                self.assertIsNone(bar.find('attributes/time'))
            else:
                self.assertEqual('-2', bar.findtext('attributes/key/fifths'))
                self.assertEqual('6', bar.findtext('attributes/time/beats'))
        after['sourcePage'] = 3
        doc['pages'].insert(1, dict(sourcePage=2, measureBeats=[], totalBeats=0,
                                    score=dict(measures=[], notes=[]), events=[]))
        _, bar = export(doc)
        self.assertIsNone(bar.find('attributes/key'))
        self.assertIsNone(bar.find('attributes/time'))

    def test_restated_key_and_active_values_remain_authoritative(self):
        from sheet_music_recognition.signature_context import openings
        doc = example()
        before, after = doc['pages']
        before['score']['firstMeasureNumber'] = 9
        before['score']['keyChanges'].insert(0, dict(measureIndex=0, fifths=1))
        after['score']['firstMeasureNumber'] = 1
        self.assertEqual(1, list(openings(doc['pages'], 0))[1][1])
        after['initialKeyFifths'] = 2
        self.assertEqual(2, list(openings(doc['pages'], 0, page_keys=True))[1][1])

    def test_only_ambiguous_unnumbered_openings_need_arrangement_resolution(self):
        from sheet_music_recognition.signature_context import openings
        before, after = example()['pages']
        before['score']['firstMeasureNumber'] = 9
        legacy = dict(sourcePage=2, events=after['events'])
        with patch('sheet_music_recognition.navigation.arrangement_ranges') as resolve:
            self.assertEqual(-2, list(openings([before, legacy], 0))[1][1])
            self.assertEqual(-2, list(openings([before, after], 0))[1][1])
            resolve.assert_not_called()
        tail = dict(sourcePage=3, measureBeats=[4], score=dict(firstMeasureNumber=2))
        with patch('sheet_music_recognition.navigation.arrangement_ranges',
                   return_value=[dict(firstPage=0), dict(firstPage=1)]) as resolve:
            self.assertEqual(0, list(openings([before, after, tail], 0))[1][1])
            resolve.assert_called_once()

    def test_courtesy_signatures_apply_to_next_page_only(self):
        first, second = export(example())
        self.assertEqual('0', first.findtext('attributes/key/fifths'))
        self.assertEqual('4', first.findtext('attributes/time/beats'))
        self.assertEqual('-2', second.findtext('attributes/key/fifths'))
        self.assertEqual('6', second.findtext('attributes/time/beats'))
        self.assertEqual('8', second.findtext('attributes/time/beat-type'))
        self.assertIsNone(second.get('implicit'))
        self.assertEqual('B', second.findtext('note/pitch/step'))
        self.assertEqual('-1', second.findtext('note/pitch/alter'))

    def test_explicit_next_signature_wins_and_gaps_do_not_borrow_courtesies(self):
        doc = example()
        doc['pages'][1]['score'].update(keyChanges=[dict(measureIndex=0, fifths=2)],
                                       meterChanges=[dict(measureIndex=0, numerator=3, denominator=4)])
        _, bar = export(doc)
        self.assertEqual('2', bar.findtext('attributes/key/fifths'))
        self.assertEqual('3', bar.findtext('attributes/time/beats'))
        _, bar = export(example(3))
        self.assertIsNone(bar.find('attributes/key'))
        self.assertIsNone(bar.find('attributes/time'))

    def test_conflicting_terminal_votes_preserve_active_signatures(self):
        doc = example()
        first = doc['pages'][0]['score']
        first['keyChanges'].extend([dict(measureIndex=0, fifths=2), dict(measureIndex=1, fifths=0)])
        first['meterChanges'].append(dict(measureIndex=1, numerator=3, denominator=4))
        _, bar = export(doc)
        self.assertIsNone(bar.find('attributes/key'))
        self.assertIsNone(bar.find('attributes/time'))

    def test_decoder_receives_context_only_for_the_intended_page(self):
        pdf = MagicMock()
        pdf.__len__.return_value = 3
        source = pdf.__getitem__.return_value
        source.get_size.return_value = (100, 100)
        source.render.return_value.to_pil.side_effect = lambda: Image.new('L', (64, 64))
        for second, key, meter in ((2, -2, (6, 8)), (3, 0, (4, 4))):
            with self.subTest(second=second), tempfile.TemporaryDirectory() as directory:
                path = Path(directory) / 'mock.pdf'
                path.write_bytes(b'original test input')
                engine = Mock()
                engine.interpret.side_effect = example(second)['pages']
                with patch.dict(sys.modules, {'pypdfium2': Mock(PdfDocument=Mock(return_value=pdf))}):
                    interpret_document(engine, path, pages=[1, second], annotations=[{}, {}], width=64)
                call = engine.interpret.call_args_list[1].kwargs
                self.assertEqual(key, call['key_fifths'])
                self.assertEqual(meter, call['meter'])

    def test_capo_and_trill_follow_the_same_key_across_page_boundaries(self):
        for source in ('initial', 'page', 'active', 'courtesy', 'gap'):
            with self.subTest(source=source):
                first = tab_page(3, 1, 3)
                second = tab_page(5 if source == 'gap' else 4, 2, 3)
                if source == 'page':
                    first['initialKeyFifths'] = 1
                elif source != 'initial':
                    first['score']['keyChanges'] = [dict(measureIndex=int(source != 'active'), fifths=1)]
                doc = dict(initialKeyFifths=int(source == 'initial'), pages=[first, second])
                note = second['score']['notes'][0]
                note['staffStep'] = 1
                expected = 56 if source == 'gap' else 57
                self.assertEqual(expected, apply_capo(doc)['pages'][1]['events'][0]['midi'])
                note.update(staffStep=0, articulations=32)
                second['events'][0].update(staffCount=1, staffIndex=0, measureIndex=0, midi=52)
                self.assertEqual(expected - 3, bind(doc)['pages'][1]['events'][0]['_trillUpperMidi'])
