# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Portable CPU session, tensor ownership, and padded-page controls."""
import sys
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock, patch

import numpy as np

from sheet_music_recognition import _onnx_segmentation as cpu


class OnnxSegmentationTest(unittest.TestCase):
    def setUp(self):
        self.session = Mock()
        self.session.get_providers.return_value = ["CPUExecutionProvider"]
        self.session.get_inputs.return_value = [
            SimpleNamespace(name="gray", shape=[1, 3, 320, 320], type="tensor(float)")]
        self.session.get_outputs.return_value = [SimpleNamespace(type="tensor(int64)")]
        self.ort = SimpleNamespace(SessionOptions=SimpleNamespace, InferenceSession=Mock(return_value=self.session))

    def engine(self):
        with (patch.dict(sys.modules, onnxruntime=self.ort),
              patch.object(cpu, "_read_model", return_value=b"source"),
              patch.object(cpu, "_asymmetric_cpu_model", return_value=b"checked")):
            return cpu.OnnxTileSegmentation("synthetic", threads=3)

    def test_checked_cpu_session_rejects_other_providers_and_wrong_graphs(self):
        self.engine()
        args, kwargs = self.ort.InferenceSession.call_args
        self.assertEqual((args[0], args[1].intra_op_num_threads), (b"checked", 3))
        self.assertEqual(kwargs["providers"], ["CPUExecutionProvider"])
        self.session.disable_fallback.assert_called_once_with()
        self.session.get_providers.return_value = ["OtherProvider", "CPUExecutionProvider"]
        with self.assertRaisesRegex(RuntimeError, "unavailable"):
            self.engine()
        self.session.get_providers.return_value = ["CPUExecutionProvider"]
        self.session.get_outputs.return_value.append(SimpleNamespace(type="tensor(bool)"))
        with self.assertRaisesRegex(ValueError, "tensor contract"):
            self.engine()
        self.session.get_outputs.return_value.pop()
        self.session.get_inputs.return_value[0].shape = [1, 1, 320, 320]
        with self.assertRaisesRegex(ValueError, "tensor contract"):
            self.engine()

    def test_unrecognized_model_and_invalid_thread_count_fail_before_session_creation(self):
        with patch.dict(sys.modules, onnxruntime=self.ort):
            with self.assertRaisesRegex(ValueError, "positive thread count"):
                cpu.OnnxTileSegmentation(Path(__file__), threads=0)
            with self.assertRaisesRegex(ValueError, "checksum"):
                cpu.OnnxTileSegmentation(Path(__file__))
            self.ort.InferenceSession.assert_not_called()

    def test_padded_tail_and_later_tied_tiles_use_the_same_pixel_owners(self):
        gray = np.zeros((13, 530), dtype=np.uint8)
        starts = [0, 192, 210]
        gray[0, starts] = [1, 2, 3]
        before = gray.copy()
        tensors = []

        def predict(outputs, inputs):
            tensor = inputs["gray"]
            tensors.append(tensor.copy())
            return [np.full((320, 320), tensor[0, 0, 0, 0], dtype=np.int64)]

        self.session.run.side_effect = predict
        result = self.engine().predict(gray)
        self.assertEqual(len(tensors), len(starts))
        expected = np.zeros_like(gray)
        best = np.zeros_like(gray)
        y, x = np.indices((13, 320))
        edge = np.minimum(np.minimum(y + 1, 320 - y), np.minimum(x + 1, 320 - x))
        for i, (start, tensor) in enumerate(zip(starts, tensors)):
            self.assertEqual(tensor.dtype, np.float32)
            self.assertEqual(tensor.shape, (1, 3, 320, 320))
            self.assertTrue(np.all(tensor[0, :, 13:] == 255))
            region = np.s_[:, start:start + 320]
            self.assertTrue(np.all(tensor[0, :, :13] == before[region]))
            owners = edge >= best[region]
            expected[region][owners] = i + 1
            best[region][owners] = edge[owners]
        np.testing.assert_array_equal(result, expected)
        np.testing.assert_array_equal(gray, before)

    def test_white_tiles_reuse_only_within_a_page(self):
        gray = np.full((320, 704), 255, dtype=np.uint8)
        gray[159, 351] = 254
        self.session.run.side_effect = [[np.full((320, 320), value, dtype=np.int64)] for value in (0, 1, 2)]
        engine = self.engine()
        first = engine.predict(gray)
        self.assertEqual(self.session.run.call_count, 2)
        self.assertEqual(first[159, [0, 351, -1]].tolist(), [0, 1, 0])
        gray.fill(255)
        self.assertTrue(np.all(engine.predict(gray) == 2))
        self.assertEqual(self.session.run.call_count, 3)

    def test_invalid_pages_and_classes_never_return_partial_labels(self):
        engine = self.engine()
        for page in (np.empty((0, 1), np.uint8), np.zeros((2, 2)), np.zeros((1, 1, 1), np.uint8)):
            with self.assertRaisesRegex(ValueError, "grayscale"):
                engine.predict(page)
        self.session.run.assert_not_called()
        for result in (np.zeros(1, np.int64), np.zeros((320, 320), np.float32),
                       np.full((320, 320), -1, np.int64), np.full((320, 320), 6, np.int64)):
            self.session.run.return_value = [result]
            with self.assertRaises(ValueError):
                engine.predict(np.zeros((2, 2), np.uint8))
