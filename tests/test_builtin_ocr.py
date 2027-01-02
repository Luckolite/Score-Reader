# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Synthetic scanned-tab regression for the installed OCR and Java decoder."""

import json
from importlib import import_module
from threading import get_ident
import subprocess
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock, patch

import numpy as np
from PIL import Image

from sheet_music_recognition.ocr import LocalOcr, _byte_detector_input, tempo_numbers, rest_count_numbers
from sheet_music_recognition.reader import Interpreter, grayscale, java_executable, write_page


ROOT = Path(__file__).resolve().parents[1]


class BuiltinOcrTests(unittest.TestCase):
    def test_coda_retry_maps_only_an_unambiguous_prefix_back_to_the_page(self):
        gray = np.full((1000, 1000), 230, np.uint8)
        caption = [[100, 700], [180, 720]]
        command = [[540, 40], [740, 120]]
        ocr = LocalOcr.__new__(LocalOcr)

        def result(boxes, texts, scores):
            return SimpleNamespace(boxes=np.asarray(boxes), txts=texts, scores=scores)

        page = result([caption], ["Coda"], [.98])
        retry = result([command], ["D.S. al"], [.84])
        ocr.engine = Mock(side_effect=[page, retry])
        words = ocr.words(gray)
        self.assertEqual((280, 1040), ocr.engine.call_args.args[0].shape)
        self.assertEqual(dict(text="D.S. al", left=.75, top=.62, right=.85, bottom=.66), words[-1])
        for rejected in (result([command], ["D.S.al"], [.79]),
                         result([command], ["D.S.al Fine"], [.99]),
                         result([command, command], ["D.S.al", "D.C.al"], [.98, .92]),
                         result([[[540, 200], [740, 240]]], ["D.S.al"], [.92])):
            ocr.engine = Mock(side_effect=[page, rejected])
            self.assertEqual(words[:1], ocr.words(gray))
        for text in ("Coda", "D.S.al", "D.C. al Fine", "D.S.", "Da Capo", "Dal Segno al Fine"):
            ocr.engine = Mock(return_value=result([caption, command], ["Coda", text], [.9, .9]))
            self.assertEqual(2, len(ocr.words(gray)))
            self.assertEqual(1, ocr.engine.call_count)

    def test_retained_tempo_crop_sharpens_only_compatible_readings(self):
        from sheet_music_recognition.ocr import _refine_opening_tempo
        gray = np.full((144, 1280), 255, np.uint8)
        old = dict(value=104, left=.06, top=.12, right=.09, bottom=.34)
        tight = dict(old, top=.2, bottom=.28)
        evidence = dict(words=[], tempoNumbers=[old])
        for target in (dict(tight, value=184), dict(tight, top=.42, bottom=.5), old):
            with patch('sheet_music_recognition.ocr._opening_tempo', return_value=[target]):
                self.assertIs(evidence, _refine_opening_tempo(gray, evidence, None))
        with patch('sheet_music_recognition.ocr._opening_tempo', return_value=[tight]):
            self.assertEqual([tight], _refine_opening_tempo(gray, evidence, None)['tempoNumbers'])
            self.assertEqual([tight], _refine_opening_tempo(gray, {}, None)['tempoNumbers'])
        self.assertEqual([old], evidence['tempoNumbers'])


    def test_header_tempo_retry_needs_equation_and_agreeing_reads(self):
        from sheet_music_recognition.ocr import _opening_tempo
        try:
            import_module("cv2")
        except ImportError:
            self.skipTest("Optional OCR dependency")
        gray = np.full((128, 480), 255, np.uint8)
        gray[20:48, 30:32] = gray[40:48, 21:32] = 0
        gray[34:36, 37:47] = gray[38:40, 37:47] = 0
        gray[30:44, 52:59] = gray[30:44, 62:69] = 0
        read = Mock(return_value=SimpleNamespace(txts=("84", "84"), scores=(.99, .99)))
        self.assertEqual([84], [t["value"] for t in _opening_tempo(gray, [], read)])
        self.assertEqual(2, len(read.call_args.args[0]))
        read.return_value = SimpleNamespace(txts=("84", "94"), scores=(.99, .99))
        self.assertEqual([], _opening_tempo(gray, [], read))
        read.reset_mock()
        word = dict(text="94", left=.10, top=.2, right=.15, bottom=.4)
        self.assertEqual([], _opening_tempo(gray, [word], read))
        gray[38:40, 37:47] = 255
        self.assertEqual([], _opening_tempo(gray, [], read))
        read.assert_not_called()


    def test_detector_worker_never_changes_caller_arithmetic_even_after_failure(self):
        from sheet_music_recognition import _ocr_engine

        def half_smallest_normal():
            value = np.array([0x00800000], dtype=np.uint32).view(np.float32)
            return (value * np.float32(.5)).view(np.uint32).item()

        before = half_smallest_normal()
        owner = get_ident()
        threads = []

        def construct(cfg):
            threads.append(get_ident())

            def infer(tensor):
                threads.append(get_ident())
                if tensor is None:
                    raise RuntimeError("detector failed")
                return tensor

            return SimpleNamespace(session=infer)

        with patch.object(_ocr_engine, "_cpu_detector", construct):
            detector = _ocr_engine._bounded_detector(None)
        with self.assertRaisesRegex(RuntimeError, "detector failed"):
            detector.session(None)
        self.assertEqual("ok", detector.session("ok"))
        self.assertNotIn(owner, threads)
        self.assertEqual([threads[0]] * 3, threads)
        self.assertEqual(before, half_smallest_normal())

    def test_detector_worker_option_is_scoped_to_the_detector_session(self):
        from rapidocr.inference_engine.onnxruntime.main import OrtInferSession

        def caller_value():
            half_normal = np.array([0x00800000], dtype=np.uint32).view(np.float32) * np.float32(.5)
            return half_normal.view(np.uint32).item()

        seen = []
        original = OrtInferSession.__init__

        def inspect_session(session, cfg):
            if cfg.get("session") is None:
                options = session._init_sess_opts(cfg.engine_cfg)
                seen.append((options.get_session_config_entry("session.set_denormal_as_zero"),
                             options.intra_op_num_threads, get_ident()))
            original(session, cfg)

        before = caller_value()
        with patch.object(OrtInferSession, "__init__", inspect_session):
            detector = LocalOcr(threads=1).engine.text_det
            detector.session(np.zeros((1, 3, 64, 96), dtype=np.float32))
        self.assertEqual([("1", 1)], [row[:2] for row in seen])
        self.assertNotEqual(get_ident(), seen[0][2])
        self.assertEqual(before, caller_value())

    def test_bound_detector_matches_ordinary_float_scores_at_two_shapes(self):
        from sheet_music_recognition import _ocr_engine

        with patch.object(_ocr_engine, "_bind_detector_output", side_effect=lambda engine: engine):
            ordinary = LocalOcr(threads=2).engine.text_det.session
        with patch.object(_ocr_engine, "_bind_detector_output", wraps=_ocr_engine._bind_detector_output) as bind:
            bounded = LocalOcr(threads=2).engine.text_det.session
        bind.assert_called_once()
        random = np.random.default_rng(807)
        for height, width in ((64, 96), (96, 64)):
            tensor = random.uniform(-1, 1, size=(1, 3, height, width)).astype(np.float32)
            expected = ordinary(tensor)
            actual = bounded(tensor)
            self.assertEqual((1, 1, height, width), actual.shape)
            np.testing.assert_array_equal(expected.view(np.uint32), actual.view(np.uint32))

    def test_scoped_ocr_reuses_only_identical_pixels_and_rebuilds_annotations(self):
        owner = Interpreter.__new__(Interpreter)
        owner.ocr = LocalOcr.__new__(LocalOcr)
        result = SimpleNamespace(
            boxes=np.array([[[1, 1], [3, 1], [3, 3], [1, 3]]], dtype=np.float32),
            txts=["4"], scores=[1.0],
        )
        engine = Mock(return_value=result)
        owner.ocr.engine = engine
        gray = np.full((8, 8), 200, dtype=np.uint8)
        with owner.reuse_decoder():
            first = owner._read_annotations(gray, None)
            first["words"][0]["text"] = "changed"
            with owner.reuse_decoder():
                again = owner._read_annotations(gray.copy(), {"tabWords": [{"text": "7"}]})
            self.assertEqual("4", again["words"][0]["text"])
            self.assertEqual([{"text": "7"}], again["tabWords"])
            engine.assert_called_once()
            gray[-1, -1] ^= 1
            owner._read_annotations(gray, None)
            self.assertEqual(2, engine.call_count)
            owner.ocr.engine = Mock(return_value=result)
            owner._read_annotations(gray, None)
            owner.ocr.engine.assert_called_once()
        self.assertIsNone(owner._last_page_ocr)
        owner._read_annotations(gray, None)
        self.assertEqual(2, owner.ocr.engine.call_count)

    def test_custom_detector_settings_use_the_original_model_factory(self):
        from sheet_music_recognition import _ocr_engine

        with (patch.object(_ocr_engine, "_use_bounded_detector", return_value=False),
              patch.object(_ocr_engine, "_bounded_detector") as bounded,
              patch.object(_ocr_engine, "TextDetector", wraps=_ocr_engine.TextDetector) as ordinary):
            LocalOcr(threads=1)
        bounded.assert_not_called()
        ordinary.assert_called_once()

    def test_detector_input_matches_original_float_bits_in_every_channel(self):
        from rapidocr.ch_ppocr_det.utils import DetPreProcess

        base = np.arange(1024, dtype=np.uint8).reshape(32, 32)
        image = np.stack((base, 255 - base, base.T), axis=-1)
        original = DetPreProcess(32, "min", [.485, .456, .406], [.229, .224, .225])
        prepare = _byte_detector_input(original)
        for pixels in (image, image[::2, 1::2]):
            tensor = prepare(pixels)
            self.assertTrue(tensor.flags.c_contiguous)
            np.testing.assert_array_equal(tensor.view(np.uint32),
                                          original(pixels).view(np.uint32))

    def test_white_page_preserves_native_annotations_and_defers_ocr_until_ink(self):
        owner = object.__new__(Interpreter)
        owner.ocr = None
        owner._threads = 2
        gray = np.full((65, 67), 255, dtype=np.uint8)
        supplied = {"tabWords": [{"text": "12"}]}
        with patch("sheet_music_recognition.ocr.LocalOcr") as create:
            result = owner._read_annotations(gray, supplied)
            self.assertEqual([], result["words"])
            self.assertEqual(supplied["tabWords"], result["tabWords"])
            create.assert_not_called()
            gray[-1, -1] = 254
            create.return_value.words.return_value = []
            owner._read_annotations(gray, None)
            create.assert_called_once_with(threads=2)
            create.return_value.words.assert_called_once_with(gray)

    def test_compound_meter_tempo_and_short_system_from_print(self):
        fixture = ROOT / 'tests/fixtures/compound-meter-score/page.png'
        with Image.open(fixture) as image:
            page = Interpreter().interpret(image, page_index=0)
        self.assertEqual([4, 3, 3], page['measureBeats'])
        self.assertEqual([(0, 4, 4), (1, 6, 8)], [
            (change['measureIndex'], change['numerator'], change['denominator'])
            for change in page['score']['meterChanges']])
        self.assertEqual([(0, 100, 1), (1, 108, 1.5)], [
            (mark['measureIndex'], mark['bpm'], mark['beatUnit'])
            for mark in page['score']['tempoChanges']])
        expected = [(0, 60, 1 / 3), (1 / 3, 62, 1 / 3), (2 / 3, 64, 1 / 3),
                    (1, 65, 1), (2, 67, 1.5), (3.5, 69, .5), (4, 67, .5),
                    (4.5, 65, .5), (5, 64, .5), (5.5, 62, 1.5),
                    (7, 64, 1), (8, 65, 1.5), (9.5, 67, .5)]
        self.assertEqual(len(expected), len(page['events']))
        for event, (onset, pitch, duration) in zip(page['events'], expected):
            self.assertEqual(pitch, event['midi'])
            self.assertAlmostEqual(onset, event['startBeat'], places=5)
            self.assertAlmostEqual(duration, event['durationBeats'], places=5)
        self.assertFalse(any(note['articulations'] & 8 for note in page['score']['notes']))

    def test_isolated_rest_count_is_offered_without_reading_a_verse_heading(self):
        # Original synthetic boxes; Java still requires a note-free heavy rest bar.
        words = [dict(text="2", left=.30, top=.20, right=.32, bottom=.22),
                 dict(text="Verse 2", left=.36, top=.19, right=.43, bottom=.21),
                 dict(text="34", left=.25, top=.20, right=.27, bottom=.22)]
        tokens = rest_count_numbers(words)
        self.assertEqual([2], [token["value"] for token in tokens])
        self.assertAlmostEqual(.30, tokens[0]["left"])

    def test_printed_tempo_line_bounds_the_digits_and_keeps_direction_anchor(self):
        # Original synthetic OCR geometry, with title and measure numbers nearby.
        words = [dict(text="J = 125", left=.15, top=.125, right=.21, bottom=.145),
                 dict(text="13", left=.06, top=.55, right=.08, bottom=.57),
                 dict(text="Op. 2023", left=.4, top=.04, right=.5, bottom=.06)]
        tokens = tempo_numbers(words)
        self.assertEqual(1, len(tokens))
        self.assertEqual(125, tokens[0]["value"])
        self.assertAlmostEqual(.15, tokens[0]["annotationLeft"])
        self.assertGreater(tokens[0]["left"], .18)
        self.assertAlmostEqual(.21, tokens[0]["right"])

    def test_scanned_pdf_staff_strokes_do_not_hide_a_twelve_fret(self):
        import pypdfium2 as pdfium

        document = pdfium.PdfDocument(ROOT / "tests/fixtures/synthetic-scanned-tab.pdf")
        page = document[0]
        bitmap = page.render(scale=2400 / page.get_width())
        try:
            gray = grayscale(bitmap.to_pil())
        finally:
            bitmap.close()
            page.close()
            document.close()
        words = LocalOcr().words(gray)
        self.assertEqual({"0", "12", "7", "3"}, {word["text"] for word in words})

    def test_scanned_frets_reach_the_decoder_without_supplied_annotations(self):
        # Newly drawn tab rules and frets, saved as pixels so rendering does not
        # vary across operating systems and font rasterizers.
        with Image.open(ROOT / "tests/fixtures/synthetic-scanned-tab.png") as image:
            gray = np.asarray(image.convert("L"), dtype=np.uint8)
        from rapidocr.main import TextClassifier, TextRecognizer
        from sheet_music_recognition import _ocr_engine

        with patch.object(_ocr_engine, "TextClassifier", wraps=TextClassifier) as classify, \
             patch.object(_ocr_engine, "TextRecognizer", wraps=TextRecognizer) as recognize:
            ocr = LocalOcr()
            self.assertEqual([], ocr.words(np.full((64, 96), 255, dtype=np.uint8)))
            classify.assert_not_called()
            recognize.assert_not_called()
            words = ocr.words(gray)
            self.assertEqual(words, ocr.words(gray))
            classify.assert_called_once()
            recognize.assert_called_once()
        self.assertEqual({"0", "12", "7", "3"}, {word["text"] for word in words})
        for fret, x in (("0", 240), ("12", 420), ("7", 590), ("3", 760)):
            word = next(word for word in words if word["text"] == fret)
            self.assertLess(abs((word["left"] + word["right"]) * 600 - x), 20)

        with tempfile.TemporaryDirectory() as folder:
            page = Path(folder) / "scan.page.gz"
            output = Path(folder) / "score.json"
            write_page(page, np.zeros_like(gray), gray, {"words": words})
            run = subprocess.run([java_executable(), "-jar", str(ROOT / "src/sheet_music_recognition/score-reader-core.jar"),
                                  str(page), str(output), "4", "4", "0"],
                                 capture_output=True, text=True)
            self.assertEqual(0, run.returncode, run.stderr)
            score = json.loads(output.read_text(encoding="utf-8"))
        self.assertEqual([64, 67, 52, 62], [event["midi"] for event in score["events"]])


if __name__ == "__main__":
    unittest.main()
