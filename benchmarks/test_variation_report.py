# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from variation_report import assess, report


def note(pitch, staff=1):
    return dict(part=1, staff=staff, measure=1, onset=0, pitch=pitch, duration=1)


class VariationReportTest(unittest.TestCase):
    def test_identical_errors_are_not_accuracy(self):
        a, b, c = note(60), note(61), note(62)
        row = assess([a, a, b], {'original': [a, b, c], 'padded': [a, c, b]})
        self.assertEqual(2, row['correctEveryView'])
        self.assertEqual(1, row['missedEveryView'])
        self.assertEqual(1, row['extraEveryView'])
        self.assertTrue(row['views']['padded']['unchanged'])
        self.assertFalse(row['exactEveryView'])

    def test_equal_totals_can_hide_lost_attacks_and_staff_changes(self):
        a, b = note(60), note(67)
        row = assess([a, b], {'original': [a, note(67, 2)], 'small': [note(60, 2), b]})
        self.assertEqual(0, row['correctEveryView'])
        self.assertEqual(0, row['missedEveryView'])
        alternate = row['views']['small']
        self.assertEqual(1, alternate['staffIndependent']['staffOnly'])
        self.assertEqual((1, 1), (alternate['lostCorrect'], alternate['gainedCorrect']))

    def test_missing_anchor_does_not_promote_another_view(self):
        row = assess([note(60)], {'original': None, 'small': [note(60)], 'large': [note(60)]})
        self.assertNotIn('unchanged', row['views']['large'])
        self.assertIsNone(row['missedEveryView'])
        self.assertFalse(row['exactEveryView'])

    def test_missing_and_invalid_exports_count_against_reference(self):
        xml = ('<score-partwise><part><measure><note><pitch><step>C</step><octave>4</octave>'
               '</pitch><duration>1</duration></note></measure></part></score-partwise>')
        with TemporaryDirectory() as work:
            root = Path(work)
            for name in ('truth', 'good', 'bad', 'missing'):
                (root / name).mkdir()
            for name in ('truth', 'good', 'bad'):
                (root / name / 'study.musicxml').write_text(xml if name != 'bad' else '<error>')
            row = report(root / 'truth', [root / n for n in ('good', 'bad', 'missing')])
        self.assertEqual(2, row['failedExports'])
        self.assertEqual(0, row['exactWorks'])
        self.assertEqual(1, row['views']['bad']['exact']['missed'])
        self.assertEqual(1, row['views']['missing']['referenceNotes'])

    def test_equal_bar_length_cannot_hide_wrong_meter(self):
        xml = ('<score-partwise><part><measure><attributes><time><beats>{}</beats>'
               '<beat-type>{}</beat-type></time></attributes><note><pitch><step>C</step>'
               '<octave>4</octave></pitch><duration>1</duration></note></measure></part>'
               '</score-partwise>')
        with TemporaryDirectory() as work:
            root = Path(work)
            for name, meter in [('truth', (6, 8)), ('good', (6, 8)), ('bad', (3, 4))]:
                (root / name).mkdir()
                (root / name / 'study.musicxml').write_text(xml.format(*meter))
            row = report(root / 'truth', [root / n for n in ('good', 'bad')])
        self.assertEqual(0, row['exactWorks'])
        views = row['works']['study.musicxml']['views']
        self.assertTrue(views['good']['meterMatched'])
        self.assertFalse(views['bad']['meterMatched'])
        self.assertTrue(views['bad']['unchanged'])
