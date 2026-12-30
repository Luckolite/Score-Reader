# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import unittest

import numpy as np

from sheet_music_recognition.scan_frame import prepare_rule_strip


def ruled(x=104, y=90, width=1536, height=384):
    gray = np.full((height, width), 255, np.uint8)
    for i in range(5):
        gray[y + i * 14:y + i * 14 + 2, x:x + 1180] = 20
    gray[y + 8:y + 80, x + 370:x + 375] = 60
    return gray


class RuleStripTest(unittest.TestCase):
    def test_regular_lattice_survives_clean_margins_and_isolated_faint_sample(self):
        expected = prepare_rule_strip(ruled())
        for x, y, width in ((2, 50, 1536), (3, 24, 1536), (138, 60, 1600), (105, 91, 1536)):
            source = ruled(x, y, width)
            frame = prepare_rule_strip(source)
            np.testing.assert_array_equal(expected.gray, frame.gray)
            restored = frame.restore((frame.gray < 200).astype(np.uint8), source.shape)
            np.testing.assert_array_equal(source < 200, restored)
        for value in (220, 234, 235, 242, 247, 248):
            source = ruled()
            source[18, 20] = value
            np.testing.assert_array_equal(expected.gray, prepare_rule_strip(source).gray)

    def test_unproved_or_substantial_exterior_ink_does_not_activate(self):
        for count, value, y in ((2, 242, 18), (1, 20, 18), (1, 242, 6), (48, 246, 18)):
            source = ruled()
            source[y, 20:20 + count] = value
            self.assertIsNone(prepare_rule_strip(source))
        self.assertIsNone(prepare_rule_strip(ruled(0)))
        self.assertIsNone(prepare_rule_strip(ruled(1)))
        self.assertIsNone(prepare_rule_strip(ruled()[90:, 105:]))
        self.assertIsNone(prepare_rule_strip(np.full((512, 1280), 255, np.uint8)))
        broad = ruled()
        broad[350:370, 300:520] = 0
        self.assertIsNone(prepare_rule_strip(broad))
