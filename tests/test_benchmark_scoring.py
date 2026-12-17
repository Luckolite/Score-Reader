# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import unittest
from fractions import Fraction

from benchmarks.scoring import compare, summarize


class StaffDiagnosticTest(unittest.TestCase):
    def setUp(self):
        self.note = dict(part=1, staff=1, measure=3, onset=Fraction(1, 3),
                         pitch=67, duration=Fraction(2, 3))

    def test_match_duplicates_once_and_prefer_the_exact_staff(self):
        other = dict(self.note, staff=2)
        row = compare([other, self.note, self.note], [other, other])
        self.assertEqual(row["exact"], dict(matched=1, missed=2, extra=1))
        self.assertEqual(row["staffIndependent"], dict(matched=2, staffOnly=1))
        summary = summarize([row, compare([self.note], [])])
        self.assertEqual(summary["staffIndependent"]["staffOnly"], 1)
        self.assertAlmostEqual(summary["staffIndependent"]["f1"], 4 / 6)
        self.assertAlmostEqual(summary["exact"]["f1"], 2 / 6)

    def test_only_staff_can_change(self):
        for field in ("part", "measure", "onset", "pitch", "duration"):
            with self.subTest(field=field):
                changed = dict(self.note, staff=2)
                changed[field] += 1
                row = compare([self.note], [changed])
                self.assertEqual(row["staffIndependent"]["matched"], 0)

    def test_historical_rows_keep_the_original_metrics(self):
        row = compare([self.note], [self.note])
        old = row.copy()
        del old["staffIndependent"]
        for report in ([old], [old, row], [row, old]):
            summary = summarize(report)
            self.assertNotIn("staffIndependent", summary)
            self.assertEqual(summary["exact"]["f1"], 1)
