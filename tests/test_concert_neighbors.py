# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Original part headers with explicit and key-derived ornament accidentals."""
from copy import deepcopy
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
import xml.etree.ElementTree as ET

from sheet_music_recognition import midi, musicxml
from test_part_pitch import page


def principal(source, index, step, accidental, pitch, flags=0):
    source['score']['notes'][index].update(staffStep=step, writtenAccidental=accidental, articulations=flags)
    source['events'][index]['midi'] = pitch


def export(source, fifths=0, written=False):
    doc = dict(pages=[source], initialKeyFifths=fifths)
    original = deepcopy(doc)
    with TemporaryDirectory() as folder:
        path = Path(folder)/'concert.musicxml'
        musicxml.write_musicxml(doc, path, written_pitch=written)
        root = ET.parse(path)
    assert doc == original
    return root


def signs(note):
    return [(m.get('placement'), m.text) for m in note.findall('notations/ornaments/accidental-mark')]


class ConcertNeighborTest(unittest.TestCase):
    def test_written_and_sounding_upper_and_lower_are_independent(self):
        src = page('Clarinet in Bb')
        principal(src, 0, 0, 0, 64, 64 | (2 << 9) | (3 << 11))
        written = export(src, written=True)
        self.assertEqual('-2', written.findtext('.//transpose/chromatic'))
        self.assertEqual([('above', 'natural'), ('below', 'sharp')], signs(written.find('.//note')))
        concert = export(src)
        self.assertIsNone(concert.find('.//transpose'))
        self.assertEqual([('above', 'flat'), ('below', 'sharp')], signs(concert.find('.//note')))
        ppq, events, _ = midi.performance_events(dict(pages=[src]))
        self.assertEqual([63, 62, 61, 62], [msg[1] for t, _, msg in events
                                          if t < ppq and msg[0] & 240 == 144 and msg[2]])

    def test_folded_key_keeps_written_register_and_uses_prior_sign(self):
        src = page('Clarinet in Bb')
        principal(src, 0, 0, 2, 63, 64)
        principal(src, 1, 1, 0, 65)
        principal(src, 2, 0, 2, 63, 64)
        principal(src, 3, 7, 2, 75, 32)
        concert = export(src, -7)
        self.assertEqual('3', concert.findtext('.//key/fifths'))
        notes = concert.findall('.//note[pitch]')
        self.assertEqual([('above', 'flat-flat'), ('below', 'flat')], signs(notes[0]))
        self.assertEqual('flat', notes[1].findtext('accidental'))
        self.assertEqual([('below', 'flat')], signs(notes[2]))
        self.assertEqual([('above', 'flat-flat')], signs(notes[3]))
        self.assertEqual([], export(src, -7, True).findall('.//accidental-mark'))

    def test_transposed_double_signs_can_need_a_triple(self):
        src = page('Clarinet in Bb')
        principal(src, 0, -2, -2, 58)
        concert = export(src)
        self.assertEqual('-3', concert.findtext('.//pitch/alter'))
        self.assertEqual('triple-flat', concert.findtext('.//accidental'))
        self.assertEqual('flat-flat', export(src, written=True).findtext('.//accidental'))

    def test_unsupported_or_stale_labels_leave_the_source_alone(self):
        stale = page('Clarinet in Bb')
        stale['sourcePage'] = 3
        for src in (page('Clarinet'), stale, page('Horn in F concert pitch')):
            principal(src, 0, 0, 0, 64, 32 | (2 << 9))
            self.assertEqual([('above', 'natural')], signs(export(src).find('.//note')))

    def test_partial_signs_respect_wave_and_neighbor_order(self):
        src = page('Clarinet in Bb')
        principal(src, 0, 0, 2, 63, 64 | (2 << 9))
        principal(src, 1, 0, 2, 63, 64 | (2 << 11))
        principal(src, 2, 0, 2, 63, 32 | 256)
        notes = export(src, -7).findall('.//note[pitch]')
        self.assertEqual([('above', 'flat'), ('below', 'flat')], signs(notes[0]))
        self.assertEqual([('above', 'flat-flat'), ('below', 'natural')], signs(notes[1]))
        glyphs = [n.tag for n in notes[2].find('notations/ornaments')]
        self.assertEqual(['trill-mark', 'accidental-mark'], glyphs[:2])
