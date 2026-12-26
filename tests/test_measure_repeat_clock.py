# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
from fractions import Fraction
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
import xml.etree.ElementTree as ET

from sheet_music_recognition.musicxml import write_musicxml
from test_musicxml_detail import simile
from test_musicxml_ornaments import document


def pulse_bars(counts, copies):
    doc = document([0] * sum(counts))
    page = doc['pages'][0]
    page['measureBeats'] = [1] * len(counts)
    page['totalBeats'] = len(counts)
    page['score']['playbackDirections'] = [simile(i) for i in copies]
    i = 0
    for bar, count in enumerate(counts):
        for column in range(count):
            onset = column / count
            page['events'][i].update(
                measureIndex=bar, sourceNoteIndex=i, startBeat=bar + onset, midi=60 + column % 4,
                durationBeats=1 / count, durationFallback=False,
                writtenPlacement=dict(principalIndex=-1, onsetBeats=onset, durationBeats=1 / count))
            page['score']['notes'][i].update(measureIndex=bar, positionInMeasure=onset)
            i += 1
    with TemporaryDirectory() as directory:
        path = Path(directory) / 'pulses.musicxml'
        write_musicxml(doc, path)
        return ET.parse(path).findall('part/measure')


class MeasureRepeatClockTest(unittest.TestCase):
    def assertPulses(self, bars, expected):
        self.assertEqual(len(bars), len(expected))
        for bar, count in zip(bars, expected):
            scale = int(bar.findtext('attributes/divisions'))
            notes = bar.findall('note[pitch]')
            self.assertEqual(count, len(notes))
            for n in notes:
                self.assertEqual(Fraction(1, count), Fraction(int(n.findtext('duration')), scale))

    def test_exact_pulses_follow_the_whole_simile_run_and_stop(self):
        for count in (7, 11, 13, 17):
            with self.subTest(count=count):
                bars = pulse_bars([count, 0, 0, 0], [1, 2])
                self.assertPulses(bars, [count, count, count, 0])
                self.assertEqual('stop', bars[-1].find('.//measure-repeat').get('type'))

    def test_conflicting_attack_keeps_its_own_grid_and_can_supply_a_new_repeat(self):
        bars = pulse_bars([11, 13, 0, 0], [1, 2])
        self.assertIsNone(bars[1].find('.//measure-repeat'))
        self.assertPulses(bars, [11, 13, 13, 0])
