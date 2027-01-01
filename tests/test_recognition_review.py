# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import hashlib
import json
import struct
import subprocess
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

import numpy as np

from sheet_music_recognition import reader
from sheet_music_recognition.whitening import WhiteningResult


class RecognitionReviewTest(unittest.TestCase):
    def test_established_meter_can_flag_newly_corrected_bars_for_review(self):
        for reviews, accept in (([0, 1, 3], True), ([0, 1, 2, 3], False)):
            with self.subTest(reviews=reviews):
                engine = reader.Interpreter.__new__(reader.Interpreter)
                engine.model_sha256 = "model"
                gray = np.zeros((20, 128), np.uint8)
                prepared = reader._PreparedPage(gray, gray, {},
                    WhiteningResult(gray, False, "raw", "raw"))

                def decode(args, _pixels):
                    retry = args[2:4] == ["3", "4"]
                    output = dict(events=[{"midi": 60}], score=dict(meterChanges=[]),
                        measureBeats=[3, 3, 3, 3 if retry else 4],
                        timingReviewMeasures=reviews if retry else [0, 1])
                    if not retry:
                        output["suggestedOpeningMeter"] = [3, 4]
                    Path(args[1]).write_text(json.dumps(output), encoding="utf-8")

                result = engine._decode_page(prepared, reader._DEFAULT_METER, 0, 0, None,
                                             run_decoder=decode)
                self.assertEqual(3 if accept else 4, result["measureBeats"][-1])
                self.assertEqual(accept, bool(result["score"]["meterChanges"]))
                self.assertEqual([3, 4] if accept else None, result.get("inferredOpeningMeter"))

    def test_proved_written_clock_preserves_one_new_timing_warning(self):
        for proved, reviews, accept in ((True, [0], True), (False, [0], False),
                                        (True, [0, 1], False)):
            with self.subTest(proved=proved, reviews=reviews):
                engine = reader.Interpreter.__new__(reader.Interpreter)
                engine.model_sha256 = "model"
                gray = np.zeros((20, 128), np.uint8)
                prepared = reader._PreparedPage(gray, gray, {},
                    WhiteningResult(gray, False, "raw", "raw"))

                def decode(args, _pixels):
                    retry = args[2:4] == ["3", "4"]
                    output = dict(events=[{"midi": 60}], score=dict(meterChanges=[]),
                        measureBeats=[3 if retry else 4] * 3,
                        timingReviewMeasures=reviews if retry else [])
                    if not retry:
                        output["suggestedOpeningMeter"] = [3, 4]
                        output["suggestedOpeningMeterWrittenClock"] = proved
                    Path(args[1]).write_text(json.dumps(output), encoding="utf-8")

                result = engine._decode_page(prepared, reader._DEFAULT_METER, 0, 0, None,
                                             run_decoder=decode)
                self.assertNotIn("suggestedOpeningMeterWrittenClock", result)
                self.assertEqual(accept, bool(result["score"]["meterChanges"]))
                self.assertEqual(reviews if accept else [], result["timingReviewMeasures"])

    def test_cropped_meter_suggestion_requires_a_default_meter_and_consistent_reread(self):
        for meter, accept in ((reader._DEFAULT_METER, True), (reader._DEFAULT_METER, False),
                              ((4, 4), False)):
            with self.subTest(meter=meter, accept=accept):
                engine = reader.Interpreter.__new__(reader.Interpreter)
                engine.model_sha256 = "model"
                gray = np.zeros((20, 128), np.uint8)
                prepared = reader._PreparedPage(gray, gray, {},
                    WhiteningResult(gray, False, "raw", "raw"))
                calls = []

                def decode(args, pixels):
                    calls.append(tuple(args[2:4]))
                    is_retry = len(calls) == 2
                    output = dict(events=[{"midi": 60}], score=dict(meterChanges=[]),
                                  measureBeats=[1.5 if is_retry and accept else 4] * 3)
                    if not is_retry:
                        output["suggestedOpeningMeter"] = [3, 8]
                    Path(args[1]).write_text(json.dumps(output), encoding="utf-8")

                result = engine._decode_page(prepared, meter, 0, 0, None, run_decoder=decode)
                self.assertNotIn("suggestedOpeningMeter", result)
                if accept:
                    self.assertEqual([dict(measureIndex=0, numerator=3, denominator=8)],
                                     result["score"]["meterChanges"])
                    self.assertTrue(any("inferred as 3/8" in line for line in result["warnings"]))
                else:
                    self.assertFalse(result["score"]["meterChanges"])
                self.assertEqual(2 if meter is reader._DEFAULT_METER else 1, len(calls))

    def test_system_reread_uses_only_requested_rows_and_keeps_page_raster_identity(self):
        from PIL import Image

        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine._model_path, engine.model_sha256 = Path("custom"), "model"
        gray = (np.arange(50 * 1024).reshape(50, 1024) // 4 % 256).astype(np.uint8)
        digest = hashlib.sha256(memoryview(gray)).hexdigest()
        prepared = reader._PreparedPage(gray, gray, {}, WhiteningResult(gray, False, digest, digest))
        worker = Mock(model_sha256="model")
        worker.predict.side_effect = np.zeros_like
        worker.paper_whitening.correct.side_effect = lambda image, _: WhiteningResult(image, False, "detail", "detail")
        windows = [[0, 512, 1024, 40, 10, 30], [10, 610, 1200, 44, 8, 30]]
        calls = []

        def decode(args, _pixels):
            reply = dict(width=1024, height=50, events=[dict(midi=60)], score={"meterChanges": []})
            if "--staff-roster-raster" in args:
                calls.append("local")
                with Path(args[-1]).open("rb") as stream:
                    self.assertEqual(stream.read(32).hex(), digest)
                    for left, right, width, height, top, bottom in windows:
                        self.assertEqual(struct.unpack(">ii", stream.read(8)), (width, height))
                        crop = Image.fromarray(gray[top:bottom, left:right]).resize((width, height), Image.Resampling.LANCZOS)
                        self.assertEqual(stream.read(width * height), crop.tobytes())
                        self.assertEqual(stream.read(width * height), bytes(width * height))
                        self.assertEqual(stream.read(width * height), crop.tobytes())
                    self.assertEqual(stream.read(), b"")
                reply["staffRosterAccepted"] = True
            else:
                calls.append("page")
                reply["staffRosterRequest"] = windows
            Path(args[1]).write_text(json.dumps(reply), encoding="utf-8")

        with patch.object(engine, "_new_review_worker", return_value=worker):
            result = engine._decode_page(prepared, reader._DEFAULT_METER, 0, 0, None, run_decoder=decode)
        self.assertEqual(calls, ["page", "local"])
        self.assertTrue(result["recognitionReview"]["partial"])
        self.assertEqual((result["width"], result["height"]), (1024, 50))
        self.assertEqual(result["paperWhitening"]["decoderRasterSha256"], digest)

    def test_contrast_retry_preserves_every_tone_before_prediction(self):
        from tempfile import TemporaryDirectory

        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine._model_path = 'custom'
        gray = np.tile(np.arange(256, dtype=np.uint8), (128, 1))
        worker = Mock()
        worker.predict.return_value = np.zeros_like(gray)
        worker.paper_whitening.correct.return_value = WhiteningResult(gray, False, "raw", "raw")
        labels = np.zeros_like(gray)
        labels[:, 113] = 4
        with TemporaryDirectory() as folder:
            source, target = Path(folder, "source"), Path(folder, "target")
            source.write_bytes(bytes(32) + struct.pack(">ii", 256, 128)
                               + gray.tobytes() + labels.tobytes() + gray.tobytes())
            self.assertTrue(engine._write_contrast_roster(worker, source, target, [(0, 256, 256, 128)]))
        expected = (25 + (gray.astype(np.float32) - 113) * (220 / (230 - 113))).clip(0, 255)
        np.testing.assert_array_equal(worker.predict.call_args.args[0], expected.astype(np.uint8))

    def test_faint_system_retries_once_and_only_changes_detection_input(self):
        from PIL import Image

        windows = [[0, 512, 1024, 40, 10, 30], [10, 610, 1200, 44, 8, 30]]
        for marked, darkness, accepted in [(True, 130, True), (True, 130, False),
                (True, 55, False), (False, 130, False)]:
            with self.subTest(marked=marked, darkness=darkness, accepted=accepted):
                engine = reader.Interpreter.__new__(reader.Interpreter)
                engine._model_path, engine.model_sha256 = Path("custom"), "model"
                gray = np.full((50, 1024), 245, np.uint8)
                gray[12:25, 45:180] = darkness
                digest = hashlib.sha256(memoryview(gray)).digest()
                prepared = reader._PreparedPage(gray, gray, {}, WhiteningResult(gray, False, "raw", "raw"))
                worker = Mock(model_sha256="model")
                worker.predict.side_effect = lambda img: np.where(img < 180, 4 - 2 * (img < 80), 0).astype(np.uint8)
                worker.paper_whitening.correct.side_effect = lambda img, _: WhiteningResult(img, False, "raw", "raw")
                calls = []

                def decode(args, _pixels):
                    reply = dict(width=1024, height=50, events=[dict(midi=60)], score={"meterChanges": []})
                    if "--staff-roster-raster" not in args:
                        calls.append("page")
                        reply["staffRosterRequest"] = windows
                    else:
                        packet = Path(args[-1])
                        calls.append(packet.name)
                        reviewed = packet.name == "staff-roster-contrast.bin"
                        with packet.open("rb") as stream:
                            self.assertEqual(stream.read(32), digest)
                            for x, right, width, height, top, bottom in windows:
                                self.assertEqual(struct.unpack(">ii", stream.read(8)), (width, height))
                                raw = Image.fromarray(gray[top:bottom, x:right]).resize(
                                    (width, height), Image.Resampling.LANCZOS)
                                self.assertEqual(stream.read(width * height), raw.tobytes())
                                labels = stream.read(width * height)
                                self.assertIn(2 if reviewed else (4 if darkness > 95 else 2), labels)
                                self.assertEqual(stream.read(width * height), raw.tobytes())
                            self.assertEqual(stream.read(), b"")
                        if accepted and reviewed:
                            reply.update(staffRosterAccepted=True, events=[dict(midi=66)])
                        elif marked:
                            reply.update(staffRosterContrastRequested=True)
                    Path(args[1]).write_text(json.dumps(reply), encoding="utf-8")

                with patch.object(engine, "_new_review_worker", return_value=worker):
                    result = engine._decode_page(prepared, reader._DEFAULT_METER, 0, 0, None, run_decoder=decode)
                expected = ["page", "staff-roster.bin"]
                if marked and darkness > 95:
                    expected.append("staff-roster-contrast.bin")
                self.assertEqual(calls, expected)
                self.assertEqual(result["events"], [dict(midi=66 if accepted else 60)])
                self.assertNotIn("staffRosterContrastRequested", result)

    def test_meter_retry_after_secondary_review(self):
        for mode, retry in (("rejected", True), ("prepare", True), ("unproved", False),
                            ("decoder", False), ("timeout", False), ("conflict", False)):
            with self.subTest(mode=mode):
                engine = reader.Interpreter.__new__(reader.Interpreter)
                engine._model_path, engine.model_sha256 = Path("custom"), "model"
                gray = np.zeros((20, 128), np.uint8)
                prepared = reader._PreparedPage(gray, gray, {},
                    WhiteningResult(gray, False, "raw", "raw"))
                worker = Mock(model_sha256="model")
                worker.predict.side_effect = np.zeros_like
                worker.paper_whitening.correct.side_effect = lambda img, _: WhiteningResult(img, False, "a", "b")
                calls = []

                def decode(args, _pixels):
                    output = dict(events=[dict(midi=60)], score=dict(meterChanges=[]))
                    if "--staff-roster-raster" in args:
                        calls.append("roster")
                        output.update(staffRosterAccepted=False)
                    elif "--review-raster" in args:
                        calls.append("detail")
                        if mode == "decoder":
                            raise RuntimeError("decoder unavailable")
                        output.update(headReviewMeasures=[1])
                        if mode == "conflict":
                            output.update(pitchDisputes=[1])
                    elif args[2:4] == ["3", "4"]:
                        calls.append("meter")
                        output.update(measureBeats=[3] * 3, headReviewMeasures=[2])
                    else:
                        calls.append("page")
                        output.update(measureBeats=[4] * 3, reviewRequest=True, headReviewMeasures=[0],
                                      suggestedOpeningMeter=[3, 4], suggestedOpeningMeterWrittenClock=mode != "unproved")
                        if mode == "rejected":
                            output.update(staffRosterRequest=[[0, 128, 1024, 160]])
                    Path(args[1]).write_text(json.dumps(output), encoding="utf-8")

                with patch.object(engine, "_new_review_worker", return_value=worker) as make:
                    if mode in ("prepare", "unproved"):
                        make.side_effect = RuntimeError("image review unavailable")
                    if mode == "timeout":
                        make.side_effect = subprocess.TimeoutExpired("detail", 1)
                    result = engine._decode_page(prepared, reader._DEFAULT_METER, 0, 0, None,
                                                 run_decoder=decode)
                self.assertEqual(retry, "meter" in calls)
                self.assertEqual([3 if retry else 4] * 3, result["measureBeats"])
                if mode == "rejected":
                    self.assertEqual(["page", "roster", "detail", "meter"], calls)
                    self.assertEqual([0, 1, 2], result["headReviewMeasures"])
                    self.assertTrue(any("noteheads" in line and "1, 2, 3" in line for line in result["warnings"]))
                if mode in ("prepare", "unproved", "decoder", "timeout"):
                    self.assertTrue(result["recognitionReview"]["unavailable"])
                    self.assertTrue(any("unavailable" in line for line in result["warnings"]))

    def test_unknown_layout_is_rejected_before_loading_model(self):
        with self.assertRaisesRegex(ValueError, "layout"):
            reader.Interpreter(page_layout="rotate")

    def decode(self, meter=reader._DEFAULT_METER, index=0, accept=True, unavailable=False, partial=False):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine._model_path, engine._threads, engine.model_sha256 = Path("custom"), 2, "model"
        engine._page_layout = "single"
        gray = np.full((48, 1024), 190, np.uint8)
        review = np.full((96, 2048), 200, np.uint8)
        prepared = reader._PreparedPage(gray, np.zeros_like(gray), {},
                WhiteningResult(gray, False, "raw", "raw"), review_gray=review)
        worker = Mock(model_sha256="model")
        worker.predict.return_value = np.zeros_like(review)
        worker.paper_whitening.correct.return_value = WhiteningResult(review, False, "new", "new")
        calls = []

        def decode(args, pixels):
            calls.append(args)
            self.assertEqual(review.size if "--review-raster" in args else gray.size, pixels)
            self.assertEqual("single", args[args.index("--layout") + 1])
            output = dict(events=[dict(x=100, y=40)], width=1024, height=48, timingReviewMeasures=[0, 2],
                          tempoReviewMeasures=[1], warnings=["Check the printed tuplet brackets in page measures 1."])
            if "--review-raster" in args:
                self.assertNotIn("--request-crop", args)
                self.assertEqual(hashlib.sha256(gray).digest() + struct.pack(">i", 96)
                                 + review.tobytes() + bytes(review.size) + review.tobytes(),
                                 Path(args[-1]).read_bytes())
                if unavailable:
                    raise RuntimeError("decoder unavailable")
                if partial:
                    output.update(events=[dict(x=100, y=40, durationBeats=.125)], partialReviewAccepted=True)
                else:
                    output.update(width=2048, height=96, reviewAccepted=accept)
                    if not accept:
                        output["headReviewMeasures"] = [1, 3]
            else:
                output["reviewRequest"] = True
            Path(args[1]).write_text(json.dumps(output), encoding="utf-8")

        with patch.object(reader, "Interpreter", return_value=worker):
            result = engine._decode_page(prepared, meter, 0, index, None, run_decoder=decode)
        self.assertNotIn("reviewRequest", result)
        self.assertNotIn("reviewAccepted", result)
        self.assertTrue(any("tempo unit" in w and "2" in w for w in result["warnings"]))
        self.assertIn("Check the printed tuplet brackets in page measures 1.", result["warnings"])
        self.assertIn("1, 3", result["warnings"][-1])
        self.assertEqual((1024, 48), (result["width"], result["height"]))
        return len(calls), result

    def test_partial_review_keeps_primary_paper_and_geometry(self):
        count, result = self.decode(partial=True)
        self.assertEqual(2, count)
        self.assertTrue(result["recognitionReview"]["partial"])
        self.assertNotIn("partialReviewAccepted", result)
        self.assertEqual([dict(x=100, y=40, durationBeats=.125)], result["events"])
        self.assertEqual("raw", result["paperWhitening"]["segmentationRasterSha256"])

    def test_explicit_and_inherited_meter_never_retried(self):
        for meter, index in [((4, 4), 0), ((3, 4), 0), (reader._DEFAULT_METER, 1)]:
            self.assertEqual(1, self.decode(meter, index)[0])

    def test_retry_keeps_requested_pixel_space_and_original_annotation_hash(self):
        count, result = self.decode()
        self.assertEqual(2, count)
        self.assertEqual(2048, result["recognitionReview"]["analysisWidth"])
        self.assertEqual([dict(x=50, y=20)], result["events"])
        self.assertEqual("new", result["paperWhitening"]["segmentationRasterSha256"])
        self.assertEqual("raw", result["paperWhitening"]["annotationRasterSha256"])

    def test_rejected_read_preserves_primary(self):
        count, result = self.decode(accept=False)
        self.assertEqual(2, count)
        self.assertNotIn("recognitionReview", result)
        self.assertEqual([1, 3], result["headReviewMeasures"])
        self.assertTrue(any("noteheads" in w and "2, 4" in w for w in result["warnings"]))
        self.assertEqual([dict(x=100, y=40)], result["events"])
        self.assertEqual("raw", result["paperWhitening"]["segmentationRasterSha256"])


    def test_unavailable_review_preserves_valid_first_read(self):
        count, result = self.decode(unavailable=True)
        self.assertEqual(2, count)
        self.assertTrue(result["recognitionReview"]["unavailable"])
        self.assertEqual([dict(x=100, y=40)], result["events"])

    def test_large_staff_review_replaces_the_cached_larger_plane(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine._model_path, engine._threads, engine.model_sha256 = Path("custom"), 2, "model"
        gray = np.full((400, 1600), 180, np.uint8)
        cached = np.full((512, 2048), 180, np.uint8)
        prepared = reader._PreparedPage(gray, np.zeros_like(gray), {},
                WhiteningResult(gray, False, "raw", "raw"), None, cached)
        worker = Mock(model_sha256="model")
        worker.predict.side_effect = np.zeros_like
        worker.paper_whitening.correct.side_effect = lambda img, _: WhiteningResult(img, False, "new", "new")

        def decode(args, pixels):
            if "--review-raster" in args:
                self.assertEqual(1600 * 400, pixels)
                self.assertEqual(200, struct.unpack(">i", Path(args[-1]).read_bytes()[32:36])[0])
                output = dict(events=[dict(x=110, y=90)], reviewAccepted=True)
            else:
                output = dict(events=[], reviewRequest=True, deepReviewRequested=True, reviewWidth=800)
            Path(args[1]).write_text(json.dumps(output), encoding="utf-8")

        with patch.object(reader, "Interpreter", return_value=worker):
            result = engine._decode_page(prepared, reader._DEFAULT_METER, 0, 0, None, run_decoder=decode)
        self.assertNotIn("reviewWidth", result)
        self.assertEqual(800, result["recognitionReview"]["analysisWidth"])
        self.assertEqual([dict(x=220, y=180)], result["events"])

    def test_deep_review_uses_a_lazy_alternate_scale_and_restores_page_coordinates(self):
        for enabled, accepted in ((True, True), (False, False), (True, False)):
            engine = reader.Interpreter.__new__(reader.Interpreter)
            engine._model_path, engine._threads, engine.model_sha256 = Path("custom"), 2, "model"
            engine._retry_uncertain = enabled
            gray = np.full((64, 2048), 180, np.uint8)
            prepared = reader._PreparedPage(gray, np.zeros_like(gray), {},
                WhiteningResult(gray, False, "raw", "raw"))
            worker = Mock(model_sha256="model")
            worker.predict.side_effect = np.zeros_like
            worker.paper_whitening.correct.side_effect = lambda img, _: WhiteningResult(img, False, "new", "new")

            def decode(args, pixels):
                if "--review-raster" in args:
                    payload = Path(args[-1]).read_bytes()
                    self.assertEqual(36 + 3 * 1792 * 56, len(payload))
                    self.assertEqual(56, struct.unpack(">i", payload[32:36])[0])
                    output = (dict(events=[dict(x=896, y=28)], reviewAccepted=True) if accepted else
                              dict(pitchDisputes=[dict(measureIndex=1, preference=0)]))
                else:
                    output = dict(events=[dict(x=12, y=6)], reviewRequest=True, deepReviewRequested=True)
                Path(args[1]).write_text(json.dumps(output), encoding="utf-8")

            with patch.object(reader, "Interpreter", return_value=worker):
                result = engine._decode_page(prepared, (6, 8), 0, 2, None, run_decoder=decode)
            self.assertNotIn("deepReviewRequested", result)
            self.assertEqual(int(enabled), worker.predict.call_count)
            self.assertEqual([dict(x=1024, y=32)] if accepted else [dict(x=12, y=6)], result["events"])
            if enabled:
                self.assertEqual(1792, result["recognitionReview"]["analysisWidth"])
                if not accepted:
                    self.assertTrue(result["recognitionReview"]["retainedOriginal"])
                    self.assertEqual(0, result["recognitionReview"]["pitchDisputes"][0]["preference"])
