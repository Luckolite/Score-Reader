# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""A decoded page retains the key and meter supplied to the interpreter."""
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET

from sheet_music_recognition.musicxml import write_musicxml
from test_boundary_signature_context import example, export


def sliced():
    page = example()['pages'][1]
    page.update(initialMeter=[6, 8], initialKeyFifths=-2)
    return dict(pages=[page])


def signature(bar):
    return tuple(bar.findtext('attributes/' + name) for name in ('key/fifths', 'time/beats', 'time/beat-type'))


class DecodedOpeningTest(unittest.TestCase):
    def test_decoded_page_has_its_own_context_without_wrapper_defaults(self):
        bar, = export(sliced())
        self.assertEqual(('-2', '6', '8'), signature(bar))
        self.assertIsNone(bar.get('implicit'))
        self.assertEqual(('B', '-1'), (bar.findtext('note/pitch/step'), bar.findtext('note/pitch/alter')))

    def test_partial_document_metadata_preserves_the_other_component(self):
        doc = sliced()
        doc['initialMeter'] = [3, 4]
        self.assertEqual(('-2', '3', '4'), signature(export(doc)[0]))
        doc = sliced()
        doc['initialKeyFifths'] = 1
        self.assertEqual(('1', '6', '8'), signature(export(doc)[0]))

    def test_explicit_printed_opening_has_priority(self):
        doc = sliced()
        doc['pages'][0]['score'].update(keyChanges=[dict(measureIndex=0, fifths=0)],
                meterChanges=[dict(measureIndex=0, numerator=3, denominator=4)])
        self.assertEqual(('0', '3', '4'), signature(export(doc)[0]))

    def test_explicit_export_options_preserve_their_authority(self):
        with tempfile.TemporaryDirectory() as d:
            target = Path(d) / 'out.musicxml'
            write_musicxml(sliced(), target, meter=(4, 4), key_fifths=0)
            self.assertEqual(('0', '4', '4'), signature(ET.parse(target).find('part/measure')))

    def test_later_metadata_does_not_prove_an_opening_or_create_a_printed_change(self):
        doc = example()
        doc['pages'][0]['score'].update(keyChanges=[], meterChanges=[])
        doc['pages'][1].update(initialMeter=[6, 8], initialKeyFifths=-2)
        first, second = export(doc)
        self.assertEqual(('0', '4', '4'), signature(first))
        self.assertEqual((None, None, None), signature(second))

    def test_malformed_opening_context_is_rejected_before_export(self):
        for field, value in [('initialMeter', None), ('initialMeter', [True, 4]),
                             ('initialMeter', [4, 3]), ('initialKeyFifths', 8), ('initialKeyFifths', False)]:
            with self.subTest(field=field, value=value):
                doc = sliced()
                doc['pages'][0][field] = value
                with self.assertRaises(ValueError):
                    export(doc)
