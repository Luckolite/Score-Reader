# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import hashlib
import struct
import unittest

import numpy as np

from sheet_music_recognition.reader import Interpreter
from sheet_music_recognition.review_frame import raw_preview_registration, raw_preview_trailer


class ReviewFrameTest(unittest.TestCase):
    def test_restore_support_excludes_quiet_gutters_and_synthetic_halo(self):
        gray = np.full((600, 640), 255, np.uint8)
        gray[28:486, 100:540] = 10
        labels, bounds = Interpreter._observed_prediction(gray, np.ones_like)
        self.assertEqual((36, 0, 604, 550), bounds)
        self.assertEqual((604 - 36) * 550, int(labels.sum()))

    def test_each_packet_uses_the_current_preview_and_preserves_plane_validation(self):
        preview = np.zeros((5, 10), np.uint8)
        retry = np.ones((10, 20), np.uint8)
        bounds = (0, 0, 10, 5), (0, 0, 20, 10)
        for value in (0, 255):
            preview[0, 0] = value
            parent, trailer = raw_preview_registration(4, preview, retry, retry, retry, *bounds)
            self.assertEqual(hashlib.sha256(preview).digest(), parent)
            self.assertEqual(hashlib.sha256(parent + trailer[:-32] + retry.tobytes() * 3).digest(), trailer[-32:])
        with self.assertRaises(ValueError):
            raw_preview_registration(4, preview, retry, retry[:, ::-1], retry, *bounds)

    def test_registration_binds_parent_header_and_aligned_planes(self):
        before = np.zeros((5, 10), np.uint8)
        retry = np.ones((10, 20), np.uint8)
        planes = (retry, retry * 2, retry * 3)
        bounds = (1, 1, 9, 4), (1, 1, 19, 9)
        packet = raw_preview_trailer(4, before, *planes, *bounds)
        header = struct.pack(">4s14i", b"GSR1", 4, 1, 10, 5, 20, 10, *bounds[0], *bounds[1])
        payload = hashlib.sha256(before).digest() + header + b"".join(x.tobytes() for x in planes)
        self.assertEqual(header + hashlib.sha256(payload).digest(), packet)
        with self.assertRaises(ValueError):
            raw_preview_trailer(-1, before, *planes, *bounds)
        with self.assertRaises(ValueError):
            raw_preview_trailer(4, before, *planes, bounds[0], (1, 1, 22, 9))
