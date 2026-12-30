# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import hashlib
from types import SimpleNamespace
import unittest

import numpy as np

from sheet_music_recognition._source_meter_crop import responses_on_original


class SourceMeterRuleTest(unittest.TestCase):
    def setUp(self):
        self.gray = np.full((48, 20), 230, dtype=np.uint8)
        for y in (0, 24):
            self.gray[y + 20] = 30
            self.gray[y + 4:y + 18, 8:12] = 25

    def read(self, *votes, measure=None):
        crop = dict(id="a" * 64, measure=measure, top=0, left=0, width=20, upperHeight=24, lowerHeight=24)
        request = dict(crops=[crop], sha256=hashlib.sha256(self.gray).hexdigest())
        predictions = iter(votes)

        def recognize(images):
            text = next(predictions)
            scores = [.61 if c == "~" else .2 if c in "?!" else .96 for c in text]
            return SimpleNamespace(txts=list(text.replace("!", "4").replace("?", "3").replace("~", "3")), scores=scores)

        result = responses_on_original(request, self.gray, SimpleNamespace(recognize_txt=recognize))
        return result[0].split()[1] if result else ""

    def test_crossing_rule_requires_agreement_inside_both_cells(self):
        self.gray[25] = 30
        self.assertEqual("3/8", self.read("~?x", "xxx", "333", "333", "888", "888"))
        self.assertEqual("", self.read("~?x", "xxx", "333", "333", "888", "444"))
        self.assertEqual("", self.read("~?x", "xxx", "333", "333", "888", "8xx"))
        self.assertEqual("", self.read("~?x", "xxx", "333", "444"))
        self.assertEqual("", self.read("~?x", "x4x"))
        self.assertEqual("", self.read("~2x", "xxx"))
        self.assertEqual("3/4", self.read("~~~", "333", "333", "???", "444", "444"))
        self.assertEqual("", self.read("~~~", "333", "333", "???", "444", "888"))
        self.assertEqual("", self.read("666", "333"))
        self.gray[25, :2] = 230
        self.assertEqual("", self.read("~?x", "xxx"))

    def test_unanimous_weak_pair_needs_both_views_of_each_digit(self):
        self.assertEqual("3/4", self.read("~??", "4!!", "444", "444", "333", "333"))
        self.assertEqual("", self.read("~??", "4!!", "444", "888"))
        self.assertEqual("", self.read("~??", "4!!", "444", "444", "333", "222"))
        self.assertEqual("", self.read("~??", "!!!"))

    def test_two_cuts_and_direct_other_digit(self):
        self.assertEqual("3/8", self.read("333", "xxx", "888", "888"))
        self.assertEqual("3/8", self.read("???", "888", "333", "333"))
        self.assertEqual("6/4", self.read("666", "444"))

    def test_disagreeing_or_unconfirmed_views(self):
        self.assertEqual("", self.read("333", "xxx", "888", "444"))
        self.assertEqual("", self.read("333", "xxx", "888", "8xx"))
        self.assertEqual("", self.read("333", "4xx", "888", "888"))
        self.assertEqual("", self.read("333", "48x"))
        self.assertEqual("", self.read("xxx", "xxx"))
        self.assertEqual("", self.read("xxx", "444"))

    def test_one_sided_ink_and_empty_staff(self):
        self.gray[44, :2] = 230
        self.assertEqual("", self.read("333", "xxx"))
        self.gray[44, :2] = 30
        self.gray[28:42, 8:12] = 230
        self.assertEqual("", self.read("333", "xxx"))

    def test_normalized_opening_requires_two_confirmed_lower_views(self):
        hints = ("~~~", "333", "333", "4!x")
        self.assertEqual("3/4", self.read(*hints, "444", "444", measure=0))
        self.assertEqual("", self.read(*hints, "444", "448", measure=0))
        self.assertEqual("", self.read(*hints, "444", "4xx", measure=0))
        self.assertEqual("", self.read(*hints, measure=1))
        self.assertEqual("", self.read("~~~", "333", "333", "4xx", measure=0))
        self.assertEqual("", self.read("~~~", "333", "333", "4!8", measure=0))
        self.gray[44] = 230
        self.assertEqual("", self.read(*hints, measure=0))

    def test_sloped_cell_requires_agreement_with_every_numeric_view(self):
        height, width = 72, 28
        image = np.full((height, width), 205, dtype=np.uint8)
        for x in range(width):
            for start in (1, 35, 67):
                image[start + (width - x) // 8, x] = 35
        for y in (6, 42):
            image[y:y + 18, 10:19] = 26

        def read(*votes):
            request = dict(crops=[dict(id="a" * 64, measure=0, top=0, left=0, width=width,
                                       upperHeight=36, lowerHeight=36)], sha256=hashlib.sha256(image).hexdigest())
            inputs = iter(votes)

            def recognize(images):
                text = next(inputs)
                return SimpleNamespace(txts=list(text), scores=[.2 if c == "x" else .97 for c in text])

            result = responses_on_original(request, image, SimpleNamespace(recognize_txt=recognize))
            return result[0].split()[1] if result else ""

        self.assertEqual("3/8", read("xxx", "xx8", "333", "333", "888", "888"))
        self.assertEqual("", read("xxx", "xx8", "333", "333", "444"))
        self.assertEqual("", read("xx2", "xx8", "333"))
        self.assertEqual("", read("xxx", "xx8", "333", "333", "888", "8xx"))
        self.assertEqual("", read("xxx", "xxx", "xxx"))
        image[:, :4] = 205
        self.assertEqual("", read("xxx", "xx8"))
