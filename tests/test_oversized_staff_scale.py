# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0

from pathlib import Path
import tempfile
from types import SimpleNamespace
import unittest

import numpy as np
from PIL import Image

from sheet_music_recognition._staff_scale import has_oversized_staff_system
from sheet_music_recognition.reader import Interpreter, recognition_grayscale


def score_raster(*, gap=38, height=1000, end=1820, slope=0, count=2):
    image = np.full((height, 2048), 250, np.uint8)
    for x in range(220, end):
        rise = slope * x // 128
        for staff in range(count):
            for line in range(5):
                y = 180 + staff * 370 + line * gap + rise
                image[y:y + 3, x] = 135
    return image


class OversizedStaffScaleTest(unittest.TestCase):
    def test_proves_sloped_or_faint_local_five_line_families(self):
        self.assertTrue(has_oversized_staff_system(score_raster(count=1, slope=2)))
        self.assertTrue(has_oversized_staff_system(score_raster()))

    def test_declines_normal_spacing_tall_page_or_short_ink(self):
        self.assertFalse(has_oversized_staff_system(score_raster(gap=18)))
        self.assertFalse(has_oversized_staff_system(score_raster(height=1300)))
        self.assertFalse(has_oversized_staff_system(score_raster(end=740)))

    def test_full_page_only_reduces_repeated_large_staves(self):
        large = score_raster(gap=34, height=2000, count=5)
        dense = score_raster(gap=17, height=2000, count=5)
        self.assertEqual(recognition_grayscale(Image.fromarray(large)).shape, (1000, 1024))
        self.assertEqual(recognition_grayscale(Image.fromarray(dense)).shape, dense.shape)
        self.assertFalse(has_oversized_staff_system(np.minimum(large, dense)))

    def test_one_long_system_keeps_its_scale_through_an_interrupted_middle_rule(self):
        image = score_raster(gap=39, count=1, end=1930)
        image[238:279, 845:1200] = 10
        self.assertTrue(has_oversized_staff_system(image))
        image[:, 845:1200] = 255
        self.assertFalse(has_oversized_staff_system(image))
        self.assertTrue(has_oversized_staff_system(score_raster(gap=30, count=1, end=1930)))
        self.assertFalse(has_oversized_staff_system(score_raster(gap=29, count=1, end=1930)))

    def test_separated_windows_require_matching_long_rules(self):
        image = score_raster(gap=39, end=1930)
        for x in (576, 1088, 1600):
            image[72:75, x:x + 96] = 10
        self.assertTrue(has_oversized_staff_system(image))
        image[:, 845:1200] = 255
        self.assertFalse(has_oversized_staff_system(image))

    def test_extreme_spacing_still_requires_a_complete_system(self):
        self.assertTrue(has_oversized_staff_system(score_raster(gap=51)))
        self.assertTrue(has_oversized_staff_system(score_raster(gap=46, count=1)))
        self.assertFalse(has_oversized_staff_system(score_raster(gap=55)))
        self.assertFalse(has_oversized_staff_system(score_raster(gap=50, end=1350)))
        image = score_raster(gap=48)
        image[30:110:16, 450:1100] = 0
        self.assertFalse(has_oversized_staff_system(image))

    def test_fixed_width_retains_the_requested_raster(self):
        image = Image.fromarray(score_raster())
        self.assertEqual(recognition_grayscale(image).shape, (469, 960))
        self.assertEqual(recognition_grayscale(image, 2048).shape, (1000, 2048))
        self.assertEqual(recognition_grayscale(image, 1024).shape, (500, 1024))

    def test_supplied_annotations_keep_nominal_width(self):
        engine = object.__new__(Interpreter)
        engine._predict_prepared_page = np.zeros_like
        engine.paper_whitening = SimpleNamespace(correct=lambda gray, labels: None)
        prepared = engine._prepare_page(Image.fromarray(score_raster()), None, {})
        self.assertEqual(prepared.gray.shape, (1000, 2048))


    def test_custom_interpret_keeps_nominal_document_width(self):
        widths = []

        class CustomInterpreter(Interpreter):
            def interpret(self, image, *, width, **kwargs):
                widths.append(width)
                return {"score": {"notes": [], "measures": [], "keyChanges": [], "meterChanges": []},
                        "events": [], "measureBeats": []}

        engine = object.__new__(CustomInterpreter)
        with tempfile.TemporaryDirectory() as folder:
            source = Path(folder) / "page.png"
            Image.new("L", (64, 64), color=255).save(source)
            engine.interpret_document(source)
        self.assertEqual(widths, [2048])


if __name__ == "__main__":
    unittest.main()
