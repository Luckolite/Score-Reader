# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Original raster workload controls; no score content or model inference."""
import unittest
from sheet_music_recognition.page_processing_budget import decoder_timeout_seconds


class PageProcessingBudgetTest(unittest.TestCase):
    def test_accepted_rasters_use_the_same_hard_deadline(self):
        for dimensions in [(2048, 2695), (2048, 3906), (2000, 4001), (2000, 9000), (2000, 10000),
                           (10000, 2000), (1, 1)]:
            with self.subTest(dimensions=dimensions):
                self.assertEqual(600, decoder_timeout_seconds(*dimensions))

    def test_invalid_or_oversized_rasters_are_rejected(self):
        for dimensions in [(0, 100), (-1, 100), (2000, 10001),
                           (True, 100), (2048.0, 9000), (2048, "9000")]:
            with self.assertRaises(ValueError):
                decoder_timeout_seconds(*dimensions)


if __name__ == '__main__':
    unittest.main()
