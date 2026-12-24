# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import unittest
from unittest.mock import Mock

import numpy as np

from sheet_music_recognition.reader import Interpreter
from sheet_music_recognition.scan_frame import prepare_scan_frame


def raster(dx=0, dy=0):
    gray = np.full((512, 640), 255, dtype=np.uint8)
    for y in range(91, 397, 53):
        for row in range(5):
            gray[y + row * 7 + dy, 83 + dx:565 + dx] = 65
    return gray


def labels(gray):
    return np.where(gray < 235, 4, 0).astype(np.uint8)


class ScanFrameTest(unittest.TestCase):
    def test_shift_keeps_the_model_input_and_restores_the_label_plane(self):
        base = prepare_scan_frame(raster())
        for dx, dy in ((13, 17), (-77, -84), (66, 13)):
            with self.subTest(dx=dx, dy=dy):
                source = raster(dx, dy)
                frame = prepare_scan_frame(source)
                self.assertEqual((frame.left - base.left, frame.top - base.top), (dx, dy))
                np.testing.assert_array_equal(base.gray, frame.gray)
                np.testing.assert_array_equal(labels(source), frame.restore(labels(frame.gray), source.shape))

    def test_clipped_and_faint_source_evidence_keep_original_frame(self):
        self.assertIsNone(prepare_scan_frame(raster(-83)))
        faint = raster()
        faint[6, 15] = 242
        self.assertIsNone(prepare_scan_frame(faint))

    def test_blank_and_near_full_pages_keep_original_frame(self):
        gray = np.full((512, 640), 255, dtype=np.uint8)
        self.assertIsNone(prepare_scan_frame(gray))
        gray[4, 4] = gray[-5, -5] = 30
        self.assertIsNone(prepare_scan_frame(gray))

    def test_reader_frames_only_the_builtin_model_prediction(self):
        engine = Interpreter.__new__(Interpreter)
        engine._model_path = None
        engine._predict_cached_page = Mock(side_effect=labels)
        source = raster(13, 17)
        np.testing.assert_array_equal(labels(source), engine._predict_prepared_page(source))
        passed, = engine._predict_cached_page.call_args.args
        self.assertNotEqual(source.shape, passed.shape)
        engine._model_path = object()
        engine._predict_prepared_page(source)
        self.assertIs(engine._predict_cached_page.call_args.args[0], source)
