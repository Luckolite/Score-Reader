# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
from fractions import Fraction
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
import xml.etree.ElementTree as ET

from sheet_music_recognition.musicxml import write_musicxml
from test_musicxml_ornaments import document
from test_musicxml_detail import simile


def paired(upper, lower, *, same_staff=False, repeat=False):
    doc = document([0] * (upper + lower))
    page = doc['pages'][0]
    page['measureBeats'] = [1, 1]
    if not same_staff:
        page['printedGrandStaff'] = dict(upperStaffIndex=0, lowerStaffIndex=1, staffCount=2)
    if repeat:
        page['score']['playbackDirections'] = [simile(1)]
    for i, (event, note) in enumerate(zip(page['events'], page['score']['notes'])):
        voice = int(i >= upper)
        staff = 0 if same_staff else voice
        count = lower if voice else upper
        onset = (i - upper * voice) / count
        note.update(staffIndex=staff, staffCount=1 if same_staff else 2, positionInMeasure=onset)
        event.update(staffIndex=staff, staffCount=note['staffCount'], sourceNoteIndex=i,
                     startBeat=onset, midi=72 - 24 * voice, durationBeats=1 / count,
                     writtenPlacement=dict(principalIndex=-1, onsetBeats=onset, durationBeats=1 / count))
    with TemporaryDirectory() as directory:
        path = Path(directory) / 'pair.musicxml'
        write_musicxml(doc, path)
        return ET.parse(path).findall('part/measure')


class GrandStaffPulseClockTest(unittest.TestCase):
    def test_proven_independent_staves_share_exact_endpoints(self):
        for upper, lower in ((11, 13), (13, 11), (11, 11), (17, 19), (11, 22), (7, 13), (29, 31)):
            with self.subTest(upper=upper, lower=lower):
                first, following = paired(upper, lower)
                self.assertEqual('10080', following.findtext('attributes/divisions'))
                self.assertClock(first, upper, lower)

    def assertClock(self, measure, upper, lower):
        scale = int(measure.findtext('attributes/divisions'))
        self.assertEqual(scale, int(measure.findtext('backup/duration')))
        for staff, count in enumerate((upper, lower), 1):
            notes = [n for n in measure.findall('note[pitch]') if n.findtext('staff') == str(staff)]
            self.assertEqual(count, len(notes))
            self.assertEqual([Fraction(1, count)] * count,
                             [Fraction(int(n.findtext('duration')), scale) for n in notes])

    def test_verified_simile_keeps_both_clocks(self):
        first, copy = paired(11, 13, repeat=True)
        self.assertClock(first, 11, 13)
        self.assertClock(copy, 11, 13)

    def test_ambiguous_staff_or_near_collisions_stay_on_default_clock(self):
        for first, _ in (paired(11, 13, same_staff=True), paired(61, 59)):
            self.assertEqual('10080', first.findtext('attributes/divisions'))
