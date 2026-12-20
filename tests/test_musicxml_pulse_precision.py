# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Rational pulses survive tick rounding in written clocks."""
from fractions import Fraction
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
import xml.etree.ElementTree as ET

from sheet_music_recognition.musicxml import write_musicxml
from tests.test_musicxml_ornaments import document


def pulse(count, *, missing=(), fallback=False, shift=0, lower=False, dynamic_column=None):
    doc = document([0] * (count - len(missing)), 1 / count)
    page = doc['pages'][0]
    page['measureBeats'] = [1, 1]
    columns = [i for i in range(count) if i not in missing]
    for i, (event, column) in enumerate(zip(page['events'], columns)):
        onset = column / count
        event.update(sourceNoteIndex=i, startBeat=onset, midi=60 + column % 4,
                     durationFallback=fallback,
                     writtenPlacement=dict(principalIndex=-1, onsetBeats=onset + shift,
                                           durationBeats=1 / count))
        page['score']['notes'][i]['positionInMeasure'] = onset
    if dynamic_column is not None:
        page['score']['dynamicChanges'] = [dict(measureIndex=0, staffIndex=0, staffCount=1,
            positionInMeasure=dynamic_column / count, decibels=-8, direction=0)]
    if lower:
        page['printedGrandStaff'] = dict(upperStaffIndex=0, lowerStaffIndex=1, staffCount=2)
        for item in page['events'] + page['score']['notes']:
            item.update(staffIndex=1, staffCount=2)
        page['score']['notes'].append(dict(measureIndex=0, staffIndex=0, staffCount=2, articulations=0))
        page['events'].append(dict(measureIndex=0, staffIndex=0, staffCount=2, midi=72,
                                   startBeat=0, durationBeats=1, sourceNoteIndex=count))
    with TemporaryDirectory() as tmp:
        path = Path(tmp) / 'pulse.musicxml'
        write_musicxml(doc, path)
        return ET.parse(path).findall('part/measure')


class PulsePrecisionTest(unittest.TestCase):
    def test_different_subdivisions_on_successive_beats_remain_exact(self):
        counts = (11, 13)
        doc = document([0] * sum(counts))
        page = doc['pages'][0]
        page['measureBeats'] = [2]
        columns = [(beat, column, count) for beat, count in enumerate(counts)
                   for column in range(count)]
        for i, (event, (beat, column, count)) in enumerate(zip(page['events'], columns)):
            onset = beat + column / count
            event.update(sourceNoteIndex=i, startBeat=onset, midi=60 + column % 4,
                         durationBeats=1 / count,
                         writtenPlacement=dict(principalIndex=-1, onsetBeats=onset,
                                               durationBeats=1 / count))
        with TemporaryDirectory() as tmp:
            path = Path(tmp) / 'mixed-pulses.musicxml'
            write_musicxml(doc, path)
            measure = ET.parse(path).find('part/measure')
            scale = int(measure.findtext('attributes/divisions'))
            self.assertEqual([Fraction(1, count) for _, _, count in columns],
                             [Fraction(int(n.findtext('duration')), scale)
                              for n in measure.findall('note')])

    def test_system_fragments_rebase_their_pulses_to_the_joined_measure(self):
        counts = (11, 13)
        doc = document([0] * sum(counts))
        page = doc['pages'][0]
        page['measureBeats'] = [1, 1]
        page['printedMeasureContinuations'] = [1]
        page['score']['measures'] = [
            dict(left=.1, right=.8, top=.1, bottom=.2),
            dict(left=.1, right=.8, top=.4, bottom=.5)]
        columns = [(bar, column, count) for bar, count in enumerate(counts)
                   for column in range(count)]
        for i, (event, (bar, column, count)) in enumerate(zip(page['events'], columns)):
            page['score']['notes'][i]['measureIndex'] = bar
            event.update(sourceNoteIndex=i, measureIndex=bar, startBeat=bar + column / count,
                         durationBeats=1 / count, midi=60 + column % 4,
                         writtenPlacement=dict(principalIndex=-1, onsetBeats=column / count,
                                               durationBeats=1 / count))
        with TemporaryDirectory() as tmp:
            path = Path(tmp) / 'joined-pulses.musicxml'
            write_musicxml(doc, path)
            measures = ET.parse(path).findall('part/measure')
            self.assertEqual(1, len(measures))
            scale = int(measures[0].findtext('attributes/divisions'))
            self.assertEqual([Fraction(1, count) for _, _, count in columns],
                             [Fraction(int(n.findtext('duration')), scale)
                              for n in measures[0].findall('note')])

    def test_exact_attacks_share_the_grid_with_a_printed_dynamic(self):
        first, following = pulse(13, dynamic_column=5)
        scale = int(first.findtext('attributes/divisions'))
        self.assertEqual(0, scale % 13)
        self.assertEqual(Fraction(5, 13), Fraction(int(first.findtext('direction/offset')), scale))
        self.assertIsNotNone(first.find('direction/direction-type/dynamics/p'))
        self.assertEqual([Fraction(1, 13)] * 13,
                         [Fraction(int(n.findtext('duration')), scale) for n in first.findall('note')])
        self.assertEqual('10080', following.findtext('attributes/divisions'))

    def test_mixed_beam_values_share_a_single_exact_beat(self):
        doc = document([0] * 42)
        page = doc['pages'][0]
        page['measureBeats'] = [1]
        for i, (event, source) in enumerate(zip(page['events'], page['score']['notes'])):
            beams, weight = (4, 1) if i < 40 else (2, 2)
            onset = (i + max(0, i - 40)) / 44
            source.update(beamCount=beams, augmentationDots=0, tupletDivisor=1, staffCount=2)
            event.update(sourceNoteIndex=i, staffCount=2, startBeat=onset, midi=60, durationBeats=weight / 44,
                         boundedBeamPulse=dict(beamCount=beams, actual=11, normal=4 // weight),
                         writtenPlacement=dict(principalIndex=-1, onsetBeats=onset, durationBeats=weight / 44))
        with TemporaryDirectory() as tmp:
            path = Path(tmp) / 'mixed.musicxml'
            write_musicxml(doc, path)
            first = ET.parse(path).find('part/measure')
            scale = int(first.findtext('attributes/divisions'))
            notes = first.findall('note')
            self.assertEqual([Fraction(1, 44)] * 40 + [Fraction(1, 22)] * 2,
                             [Fraction(int(n.findtext('duration')), scale) for n in notes])
            self.assertEqual(['64th'] * 40 + ['16th'] * 2, [n.findtext('type') for n in notes])
            page['events'][0]['boundedBeamPulse']['normal'] = 3
            with self.assertRaisesRegex(ValueError, 'Unbound normalized'):
                write_musicxml(doc, path)

    def test_joined_lower_pulses_preserve_the_upper_voice_and_backup(self):
        first, following = pulse(11, lower=True)
        scale = int(first.findtext('attributes/divisions'))
        self.assertEqual(0, scale % 11)
        self.assertEqual(scale, int(first.findtext('backup/duration')))
        self.assertEqual(scale, int(first.findtext('note[staff="1"]/duration')))
        self.assertEqual([scale // 11] * 11,
                         [int(n.text) for n in first.findall('note[staff="2"]/duration')])

    def test_exact_attacks_across_voices_and_rests(self):
        for count, missing in [(11, ()), (19, (3,)), (13, (6,))]:
            first, following = pulse(count, missing=missing)
            divisions = int(first.findtext('attributes/divisions'))
            self.assertEqual('10080', following.findtext('attributes/divisions'))
            cursor = 0
            attacks = []
            for node in first:
                duration = int(node.findtext('duration', '0'))
                if node.find('pitch') is not None:
                    attacks.append(Fraction(cursor, divisions))
                    self.assertEqual(Fraction(1, count), Fraction(duration, divisions))
                cursor += -duration if node.tag == 'backup' else duration
            self.assertEqual(divisions, cursor)
            self.assertEqual([Fraction(i, count) for i in range(count) if i not in missing],
                             sorted(attacks))

    def test_ordinary_incomplete_and_fallback_clocks_keep_standard_grid(self):
        for first, _ in [pulse(7), pulse(11, missing=(1, 3)), pulse(13, fallback=True),
                         pulse(11, shift=.0001)]:
            self.assertEqual('10080', first.findtext('attributes/divisions'))
