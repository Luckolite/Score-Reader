# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import struct
import unittest

from sheet_music_recognition.guide_layout_wire import CAMERA_CORNERS, camera_frame_bytes


class CameraOrientationTest(unittest.TestCase):
    def test_full_frame_turns(self):
        for corners in ((1, 0, 1, 1, 0, 1, 0, 0), (1, 1, 0, 1, 0, 0, 1, 0), (0, 1, 0, 0, 1, 0, 1, 1)):
            frame = dict(zip(CAMERA_CORNERS, corners))
            self.assertEqual(corners, struct.unpack(">8f", camera_frame_bytes(frame)[-32:]))

    def test_inexact_or_mirrored_turns_are_rejected(self):
        for corners in ((1, 0, 0, 0, 0, 1, 1, 1), (1, 0, 1, 1, 0, 1, 0, .01)):
            with self.assertRaises(ValueError):
                camera_frame_bytes(dict(zip(CAMERA_CORNERS, corners)))
