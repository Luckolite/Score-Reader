# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import hashlib
import json
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

import numpy as np

from sheet_music_recognition import reader
from sheet_music_recognition.whitening import WhiteningResult


class CropTransportTest(unittest.TestCase):
    def test_meter_response_requires_the_same_accepted_crop_and_bars(self):
        original = np.full((48, 1024), 245, np.uint8)
        crop = np.full((54, 1024), 200, np.uint8)
        prepared = reader._PreparedPage(original, np.zeros_like(original), {},
                WhiteningResult(original, False, "original", "original"))
        worker = Mock(model_sha256="custom")
        worker.predict.return_value = np.zeros_like(crop)
        worker.paper_whitening.correct.return_value = WhiteningResult(crop, False, "fresh", "fresh")
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine._model_path, engine._threads, engine.model_sha256 = Path("custom.tflite"), 2, "custom"
        engine.ocr = Mock()

        for mode in ("accepted", "rejected", "changed", "lost"):
            def decode(args, pixels):
                output = Path(args[1])
                if "--request-crop" in args:
                    crop.tofile(args[args.index("--request-crop") + 1])
                    page = dict(cropRequest=[1024, 54])
                else:
                    self.assertIn("--supply-auto-crop", args)
                    self.assertEqual(crop.size, pixels)
                    self.assertEqual("--source-meter-crops", args[-2])
                    response = args[-1] != "request"
                    page = dict(events=[], cropAccepted=mode != ("lost" if response else "rejected"),
                                score=dict(measures=[2 if response and mode == "changed" else 1],
                                           meterChanges=[2] if response else []))
                    if not response:
                        page["sourceMeterCrops"] = {"crops": [1]}
                    else:
                        self.assertEqual("a" * 64 + " 2/4", Path(args[-1]).read_text().strip())
                        page["reviewRequest"] = True
                output.write_text(json.dumps(page))

            with (self.subTest(mode=mode),
                  patch.object(reader, "Interpreter", return_value=worker),
                  patch("sheet_music_recognition._source_meter_crop.responses_on_original",
                        return_value=("a" * 64 + " 2/4",)) as read):
                result = engine._decode_page(prepared, reader._DEFAULT_METER, 0, 0, None, run_decoder=decode)
                if mode == "rejected":
                    read.assert_not_called()
                else:
                    np.testing.assert_array_equal(crop, read.call_args.args[1])
                self.assertEqual([2] if mode == "accepted" else [], result["score"]["meterChanges"])
                for key in ("reviewRequest", "sourceMeterCrops", "cropAccepted"):
                    self.assertNotIn(key, result)

    def test_structural_review_preserves_the_camera_response_and_supplied_meter(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine._model_path, engine._threads, engine.model_sha256 = Path("custom.tflite"), 2, "custom"
        original = np.full((48, 1024), 245, np.uint8)
        crop = np.full((54, 1024), 200, np.uint8)
        prepared = reader._PreparedPage(original, np.zeros_like(original), {},
                WhiteningResult(original, False, "original", "original"))
        worker = Mock(model_sha256="custom")
        worker.predict.side_effect = np.zeros_like
        worker.paper_whitening.correct.side_effect = lambda gray, _: WhiteningResult(gray, False, "read", "read")

        def decode(args, pixels):
            self.assertEqual(["2", "4"], args[2:4])
            option = args[-2]
            if option == "--request-crop":
                Path(args[-1]).write_bytes(crop.tobytes())
                result = dict(cropRequest=[1024, 54])
            elif option == "--supply-crop":
                result = dict(events=[], cropAccepted=True, reviewRequest=True,
                              structureReviewRequested=True, reviewWidth=1536)
            else:
                self.assertEqual("--review-raster", option)
                camera = Path(args[args.index("--supply-crop") + 1]).read_bytes()
                self.assertEqual(hashlib.sha256(crop).digest(), camera[:32])
                self.assertEqual(hashlib.sha256(original).digest(), Path(args[-1]).read_bytes()[:32])
                self.assertEqual(72 * 1536, pixels)
                result = dict(events=[dict(x=384, y=18)], reviewAccepted=True)
            Path(args[1]).write_text(json.dumps(result), encoding="utf-8")

        with patch.object(reader, "Interpreter", return_value=worker):
            result = engine._decode_page(prepared, (2, 4), 0, 3, None, run_decoder=decode)
        self.assertEqual([dict(x=256, y=12)], result["events"])
        self.assertEqual(2, worker.predict.call_count)
        self.assertNotIn("structureReviewRequested", result)

    def test_missing_rule_on_accepted_crop_reuses_its_plane_and_source_coordinates(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine._model_path, engine._threads, engine.model_sha256 = Path("custom.tflite"), 2, "custom"
        source = np.full((48, 1024), 245, np.uint8)
        crop = np.full((54, 1024), 200, np.uint8)
        prepared = reader._PreparedPage(source, np.zeros_like(source), {},
                WhiteningResult(source, False, "source", "source"))
        worker = Mock(model_sha256="custom")
        worker.predict.side_effect = np.zeros_like
        worker.paper_whitening.correct.side_effect = lambda gray, _: WhiteningResult(gray, False, "read", "read")
        original_events = [dict(x=256, y=12)]
        corrected_events = [dict(x=384, y=18)]

        for accept in (True, False):
            with self.subTest(accept=accept):
                def decode(args, pixels):
                    option = args[-2]
                    if option == "--request-crop":
                        Path(args[-1]).write_bytes(crop.tobytes())
                        result = dict(cropRequest=[1024, 54])
                    elif option == "--supply-crop":
                        result = dict(events=original_events, cropAccepted=True, reviewRequest=True,
                                      structureReviewRequested=True, cropStructureReviewRequested=True,
                                      measureGridUncertain=True)
                    else:
                        self.assertEqual("--review-crop-raster", option)
                        self.assertIn("--supply-crop", args)
                        packet = Path(args[-1]).read_bytes()
                        self.assertEqual(hashlib.sha256(crop).digest(), packet[:32])
                        self.assertEqual(108 * 2048, pixels)
                        self.assertEqual(bytes([200]) * pixels, packet[36:36 + pixels])
                        result = dict(cropReviewAccepted=accept, cropAccepted=True, events=corrected_events)
                    Path(args[1]).write_text(json.dumps(result), encoding="utf-8")

                with patch.object(reader, "Interpreter", return_value=worker):
                    result = engine._decode_page(prepared, (2, 4), 0, 3, None, run_decoder=decode)
                self.assertEqual(corrected_events if accept else original_events, result["events"])
                self.assertEqual(not accept, result.get("measureGridUncertain", False))
                self.assertNotIn("cropStructureReviewRequested", result)
        self.assertEqual(4, worker.predict.call_count)

    def test_over_limit_uses_bounded_oriented_luminance_with_no_strip_seams(self):
        from PIL import Image, ImageOps
        rgba = np.random.default_rng(42).integers(0, 256, (180, 240, 4), dtype=np.uint8)
        rgba[:20, :, 3] = 0
        for orientation in range(1, 9):
            with self.subTest(orientation=orientation):
                image = Image.fromarray(rgba)
                image.getexif()[274] = orientation
                preview = reader.grayscale(image, 64)
                source = reader._luminance(ImageOps.exif_transpose(image))
                with patch.object(reader, "_SOURCE_PIXELS", 240 * 180):
                    np.testing.assert_array_equal(source, reader._crop_source(image, preview))
                with patch.object(reader, "_SOURCE_PIXELS", 240 * 180 - 1), patch.object(reader, "_SAMPLE_EDGE", 160):
                    actual = reader._crop_source(image, preview)
                expected = reader._luminance(image).resize((160, 120), Image.Resampling.LANCZOS)
                expected.getexif()[274] = orientation
                image.close()
                np.testing.assert_array_equal(actual, np.asarray(ImageOps.exif_transpose(expected)))

    def test_bounded_crop_does_not_upsample_a_narrow_source(self):
        from PIL import Image
        image = Image.new("L", (80, 300), 128)
        with patch.object(reader, "_SOURCE_PIXELS", 1000), patch.object(reader, "_SAMPLE_EDGE", 160):
            self.assertIsNone(reader._crop_source(image, reader.grayscale(image, 64)))

    def test_original_raster_is_oriented_and_survives_input_close(self):
        from PIL import Image
        image = Image.fromarray(np.arange(96 * 64, dtype=np.uint8).reshape(96, 64))
        image.getexif()[274] = 6
        preview = reader.grayscale(image, 64)
        original = reader._crop_source(image, preview)
        expected = np.rot90(np.asarray(image), -1)
        image.close()
        self.assertEqual((64, 96), original.shape)
        np.testing.assert_array_equal(expected, original)

    def test_original_crop_replaces_preview_before_prediction(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine._model_path, engine._threads, engine.model_sha256 = Path("custom.tflite"), 2, "custom"
        gray = np.full((64, 2048), 230, np.uint8)
        original = np.full((128, 4096), 171, np.uint8)
        prepared = reader._PreparedPage(gray, np.zeros_like(gray), {},
                WhiteningResult(gray, False, "raw", "raw"), original)
        worker = Mock(model_sha256="custom")
        crop = np.full((48, 1024), 171, np.uint8)
        worker.predict.return_value = np.zeros_like(crop)
        worker.paper_whitening.correct.return_value = WhiteningResult(crop, False, "fresh", "fresh")

        def decode(args, pixels):
            self.assertEqual(max(gray.size, crop.size) if args[-2].startswith("--supply-") else gray.size,
                             pixels)
            output = Path(args[1])
            if "--crop-source" in args:
                src = Path(args[args.index("--crop-source") + 1])
                self.assertEqual(src.read_bytes(), reader.struct.pack(">ii", 4096, 128) + original.tobytes())
            if args[-2] == "--request-detail":
                output.write_text(json.dumps({"sourceRequest": True}))
            elif args[-2] == "--request-crop":
                crop_pixels = crop if "--crop-source" in args else np.zeros_like(crop)
                Path(args[-1]).write_bytes(crop_pixels.tobytes())
                output.write_text(json.dumps({"cropRequest": [1024, 48]}))
            else:
                self.assertIn("--crop-source", args)
                self.assertEqual(expected, args[-2])
                self.assertEqual(hashlib.sha256(crop).digest(), Path(args[-1]).read_bytes()[:32])
                output.write_text(json.dumps({"events": [], "cropAccepted": True}))

        with patch.object(reader, "Interpreter", return_value=worker):
            for meter, expected in ((reader._DEFAULT_METER, "--supply-auto-crop"),
                                    ((4, 4), "--supply-crop"), ((2, 4), "--supply-crop")):
                with self.subTest(expected=expected, meter=meter):
                    worker.predict.reset_mock()
                    engine._decode_page(prepared, meter, 0, None, None, run_decoder=decode)
                    worker.predict.assert_called_once()
                    np.testing.assert_array_equal(worker.predict.call_args.args[0], crop)

    def test_fresh_prediction_uses_isolated_model_and_keeps_annotations_on_original(self):
        for accepted in (False, True):
            with self.subTest(accepted=accepted):
                engine = reader.Interpreter.__new__(reader.Interpreter)
                engine._model_path = Path("custom.tflite")
                engine._threads = 2
                engine.model_sha256 = "custom"
                source = np.full((30, 32), 255, np.uint8)
                prepared = reader._PreparedPage(source, np.zeros_like(source), {},
                    WhiteningResult(source, False, "original", "original"))
                crop = np.arange(48 * 32, dtype=np.uint8).reshape(48, 32)
                worker = Mock(model_sha256="custom")
                worker.predict.return_value = np.ones_like(crop)
                worker.paper_whitening.correct.return_value = WhiteningResult(
                    crop // 2, True, "enlarged", "whitened")

                def decode(args, pixels):
                    self.assertEqual(crop.size if args[-2] == "--supply-crop" else source.size, pixels)
                    output = Path(args[1])
                    path = Path(args[-1])
                    if args[-2] == "--request-crop":
                        path.write_bytes(crop.tobytes())
                        output.write_text(json.dumps({"cropRequest": [32, 48]}))
                    else:
                        self.assertEqual("--supply-crop", args[-2])
                        self.assertEqual(hashlib.sha256(crop).digest() + bytes([1]) * crop.size
                                         + (crop // 2).tobytes(), path.read_bytes())
                        # A rejected crop can still be followed by an ordinary camera correction.
                        output.write_text(json.dumps({"events": [], "cameraPerspective": {},
                                                      "cropAccepted": accepted}))

                with patch.object(reader, "Interpreter", return_value=worker) as create:
                    result = engine._decode_page(prepared, (4, 4), 0, 1, "violin", run_decoder=decode)
                create.assert_called_once_with(engine._model_path, 2)
                np.testing.assert_array_equal(crop, worker.predict.call_args.args[0])
                self.assertNotIn("cropAccepted", result)
                proof = result["paperWhitening"]
                self.assertEqual("original", proof["annotationRasterSha256"])
                self.assertEqual("enlarged" if accepted else "original", proof["segmentationRasterSha256"])
                self.assertEqual("whitened" if accepted else "original", proof["decoderRasterSha256"])

    def test_truncated_request_never_reaches_the_model(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        gray = np.zeros((30, 32), np.uint8)
        prepared = reader._PreparedPage(gray, gray, {}, WhiteningResult(gray, False, "raw", "raw"))

        def decode(args, pixels):
            self.assertEqual(gray.size, pixels)
            Path(args[-1]).write_bytes(b"")
            Path(args[1]).write_text(json.dumps({"cropRequest": [32, 48]}))

        with self.assertRaisesRegex(ValueError, "Invalid crop dimensions"):
            engine._decode_page(prepared, (4, 4), 0, None, None, run_decoder=decode)
