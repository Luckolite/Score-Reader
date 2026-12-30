# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Keep tile replay, tone decisions and route admission exact."""
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import xml.etree.ElementTree as ET

import numpy as np
from PIL import Image

from sheet_music_recognition.v11print import Backend, Reader11, reader10, reader11, reader8, tone
from sheet_music_recognition.v11print.tone_guard import ambiguous


class Tiles:
    model_sha256 = Backend.model_sha256

    def __init__(self, byte_tiles):
        self.independent_byte_tiles = byte_tiles
        self.count = 0

    def segment(self, batch):
        assert batch.dtype == (np.uint8 if self.independent_byte_tiles else np.float32)
        assert 1 <= len(batch) <= 8
        self.count += len(batch)
        # Every pixel depends on tile context, including white padding.
        return ((batch[:, 0].astype(np.uint32) + np.arange(320)
                 + batch.sum(axis=(1, 2, 3), dtype=np.int64)[:, None, None]) % 6).astype(np.uint8)


def predicted(gray, byte_tiles):
    backend = Tiles(byte_tiles)
    result = Reader11(backend, decoder=lambda *_: None).predict(gray)
    return result, backend.count


class PrintReuseTests(unittest.TestCase):
    def test_byte_tiles_reuse_across_chunks_with_padding_and_ties(self):
        for shape in [(93, 4096), (3400, 340), (320, 320), (770, 773)]:
            with self.subTest(shape=shape):
                image = np.full(shape, 255, np.uint8)
                expected, _ = predicted(image, False)
                actual, calls = predicted(image, True)
                self.assertEqual(calls, 1)
                np.testing.assert_array_equal(expected, actual)
                image[17, 17] = 0
                image[-71, -35] = 77
                with patch("sheet_music_recognition._tile_plan.zlib.crc32", return_value=1):
                    actual, _ = predicted(image[:, ::-1], True)
                np.testing.assert_array_equal(actual, predicted(image[:, ::-1], False)[0])

    def test_tone_context_reuses_histogram_without_cross_read_state(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "page.png"
            for gray in (np.full((180, 220), 255, np.uint8),
                         np.tile(np.arange(220, dtype=np.uint8), (180, 1))):
                Image.fromarray(gray).save(path)
                with patch.object(tone, "_statistics", wraps=tone._statistics) as calls:
                    out, context = tone.prepare_with_context(path, Path(d) / "new.png")
                    self.assertEqual(1, calls.call_count)
                self.assertEqual(context, ambiguous(path, out))
            Image.new("RGBA", (180, 220)).save(path)
            self.assertEqual((path, None), tone.prepare_with_context(path, Path(d) / "new.png"))

    def test_measure_routes_share_one_tree_per_stage(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "score.musicxml"
            for direction in ('<octave-shift type="down" size="15"/>', ""):
                path.write_text("<score-partwise><part><measure>" + direction +
                                "</measure></part></score-partwise>")
                with patch.object(ET, "parse", wraps=ET.parse) as parse:
                    self.assertEqual({"pitch"} if direction else set(), reader11.routes(path))
                    self.assertEqual([], reader10.eligible(path))
                    self.assertEqual(2, parse.call_count)

    def test_scale_gate_does_not_reprepare_when_native_size_is_already_used(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "page.png"
            Image.new("L", (1400, 640)).save(path)
            doc = {"pages": [{"width": 1400, "timingReviewMeasures": [1],
                              "events": [{"staffIndex": n} for n in range(3)]}]}
            with patch.object(reader8.PrintReader, "read", return_value=doc), \
                    patch.object(reader8, "prepare_path", side_effect=AssertionError):
                self.assertIs(reader8.ScaleReader.__new__(reader8.ScaleReader).read(path, path), doc)

    def test_component_prefilter_preserves_ids_across_strips_and_cutoffs(self):
        from sheet_music_recognition.v11print.digits import _tuplet_components

        boxes = np.zeros((16400, 5), dtype=np.int32)
        for i, (w, h, area) in enumerate((
            (14, 25, 100), (15, 25, 100), (28, 25, 200), (27, 25, 200),
            (10, 10, 19), (10, 10, 20), (10, 10, 50), (10, 10, 49),
            (30, 54, 700), (31, 54, 700), (30, 55, 710),
        )):
            boxes[16380 + i] = [0, 0, w, h, area]
        expected = [i for i, (_, _, w, h, area) in enumerate(boxes)
                    if 10 <= h <= 54 and 0.56 * h < w < 1.12 * h
                    and 0.19 * w * h < area < 0.50 * w * h]
        self.assertEqual(expected, [i for i, _ in _tuplet_components(boxes)])

    def test_numerals_restore_strided_and_nonbyte_inputs(self):
        from sheet_music_recognition.v11print.digits import numerals

        with Image.open(Path(__file__).parent / "fixtures/synthetic-scanned-tab.png") as image:
            gray = np.asarray(image.convert("L").resize((1200, 600)))
        expected = numerals(gray)
        self.assertTrue(expected)
        self.assertEqual(expected, numerals(np.asfortranarray(gray)))
        self.assertEqual(expected, numerals(gray.astype(np.float32)))
        self.assertEqual([], numerals(np.zeros((1, 1), np.uint8)))

    def test_low_contrast_retry_uses_one_histogram(self):
        from sheet_music_recognition.v11print import reader7

        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "strip.png"
            gray = np.tile(np.linspace(202, 255, 800, dtype=np.uint8), (300, 1))
            gray[::7] -= 110
            Image.fromarray(gray).save(path)
            with patch.object(reader7, "_statistics", wraps=tone._statistics) as calls, \
                    patch.object(tone, "_statistics", side_effect=AssertionError):
                np.testing.assert_array_equal(gray, reader7.candidate(path))
                self.assertEqual(calls.call_count, 1)

    def test_pinned_single_tile_onnx_session_reuses_identical_inputs(self):
        class Session:
            calls = 0

            def run(self, outputs, inputs):
                tile = inputs["tile"]
                assert tile.dtype == np.float32 and tile.shape == (1, 1, 320, 320)
                self.calls += 1
                return (np.arange(6)[None, :, None, None] == tile,)

        net = Backend.__new__(Backend)
        net.session = Session()
        net.defaults = {}
        reader = Reader11(net, decoder=lambda *_: None)
        gray = np.full((320, 1800), 4, np.uint8)
        np.testing.assert_array_equal(reader.predict(gray), gray)
        self.assertEqual(1, net.session.calls)
