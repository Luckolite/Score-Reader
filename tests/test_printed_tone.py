# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Uneven illumination controls for the optional printed raster reader."""

import unittest
from unittest.mock import patch

import numpy as np

from sheet_music_recognition.v11print import tone


class PrintedToneTests(unittest.TestCase):
    def test_gradient_ink_uses_one_histogram_pass(self):
        # Odd, non-tile dimensions exercise padding. Mirror for a strided input.
        paper = np.linspace(142, 234, 481, dtype=np.uint8)
        gray = np.broadcast_to(paper, (241, paper.size)).copy()
        gray[::9] -= 100
        expected = np.full_like(gray, 255)
        expected[::9] = 0
        for image, result in ((gray, expected), (gray[:, ::-1], expected[:, ::-1])):
            before = image.copy()
            with patch.object(tone, "_statistics", wraps=tone._statistics) as stats:
                actual = tone.prepare(image)
                self.assertEqual(stats.call_count, 1)
            np.testing.assert_array_equal(actual, result)
            np.testing.assert_array_equal(image, before)
            mask, confidence = tone.simplify(image)
            self.assertEqual(confidence, 1.0)
            np.testing.assert_array_equal(mask, result)

    def test_no_ink_preserves_original_object(self):
        page = np.full((193, 241), 255, np.uint8)
        self.assertIs(tone.prepare(page), page)
        self.assertIs(tone.simplify(page)[0], page)
