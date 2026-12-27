# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""The bracket alters playback only. Keep the affected written notes and caption."""
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

from sheet_music_recognition.musicxml import write_musicxml
from test_pass_omission import passage


def export(page):
    with tempfile.TemporaryDirectory() as folder:
        path = Path(folder) / 'bracket.musicxml'
        write_musicxml(dict(pages=[page]), path)
        return ET.parse(path)


class OmissionXmlTest(unittest.TestCase):
    def test_single_staff_caption_at_affected_attack(self):
        page = passage()
        doc = export(page)
        upper, lower = doc.findall('part')
        self.assertEqual(['Don’t play 2nd time —'], [d.text for d in upper.findall('.//words')])
        self.assertFalse(lower.findall('.//words'))
        caption = next(d for d in upper.findall('measure/direction')
                       if d.find('direction-type/words') is not None)
        self.assertEqual(upper.findtext('measure/attributes/divisions'), caption.findtext('offset'))
        self.assertEqual(1, len(upper.findall('.//accent')))
        self.assertEqual(1, len(upper.findall('.//trill-mark')))
        page['score']['notes'][2]['positionInMeasure'] = .375
        self.assertFalse(export(page).findall('.//words'))
