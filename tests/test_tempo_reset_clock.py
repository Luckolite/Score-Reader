# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path
from sheet_music_recognition.musicxml import DIVISIONS, write_musicxml
from test_source_tempo_clock import document


def score(at, visual):
    doc = document()
    page = doc['pages'][0]
    source = page['score']
    page['events'][0]['startBeat'] = at
    source['notes'][0]['leadingRestBeats'] = at
    source['tempoChanges'][0]['positionInMeasure'] = visual
    caption = source['expressiveEvents'][0]
    caption['start']['quarterBeatOffset'] = visual * 4
    caption['evidence'][0]['visualX'] = .2 + .6 * visual
    return doc


def export(doc):
    before = copy.deepcopy(doc)
    with tempfile.TemporaryDirectory() as folder:
        path = Path(folder) / 'owned.musicxml'
        write_musicxml(doc, path, bpm=82)
        result = ET.parse(path).findall('part/measure')
    if before != doc:
        raise AssertionError('Changed source tempo context')
    return result


class TempoResetClockTest(unittest.TestCase):
    def test_initial_sound_uses_same_clock_as_the_printed_direction(self):
        for at, visual in ((0, .374), (1.5, 0), (0, 0), (1.5, .374)):
            with self.subTest(at=at, visual=visual):
                bar, = export(score(at, visual))
                self.assertEqual(['82'] if at else [], [s.get('tempo') for s in bar.findall('sound')])
                marks = [d for d in bar.findall('direction') if d.find('sound') is not None]
                self.assertEqual([int(at * DIVISIONS)], [int(d.findtext('offset')) for d in marks])
                self.assertEqual(['96'], [d.find('sound').get('tempo') for d in marks])

    def test_restart_must_not_inherit_last_arrangements_rate_before_delayed_mark(self):
        doc = score(1.5, 0)
        page = doc['pages'][0]
        page['score']['firstMeasureNumber'] = 1
        opening = copy.deepcopy(page)
        opening['score']['expressiveEvents'] = []
        opening['score']['tempoChanges'][0]['bpm'] = 140
        doc['pages'].insert(0, opening)
        first, second = export(doc)
        self.assertEqual('140', first.find('.//sound').get('tempo'))
        self.assertEqual(['82'], [s.get('tempo') for s in second.findall('sound')])

    def test_lost_owner_uses_the_original_visual_position(self):
        doc = score(1.5, 0)
        doc['pages'][0]['score']['expressiveEvents'] = []
        bar, = export(doc)
        self.assertEqual([], bar.findall('sound'))
        self.assertEqual('0', bar.findtext('direction/offset'))
