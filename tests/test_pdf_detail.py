# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import io
import unittest
from importlib import import_module
from threading import Event

import numpy as np
from PIL import Image, ImageDraw

from sheet_music_recognition._pdf_detail import possible_surround, render_detail


class PdfDetailTest(unittest.TestCase):
    def test_tall_page_limits_preview_before_allocating_the_bitmap(self):
        try:
            import pypdfium2 as pdfium
        except ImportError:
            self.skipTest("PDF extra not installed")
        from pathlib import Path
        from tempfile import TemporaryDirectory
        from unittest.mock import Mock, patch
        from sheet_music_recognition.document import interpret_document

        with TemporaryDirectory() as folder:
            path = Path(folder) / "tall.pdf"
            pdf = pdfium.PdfDocument.new()
            try:
                pdf.new_page(10, 10_000).close()
                pdf.save(path)
            finally:
                pdf.close()

            with patch.object(pdfium.PdfPage, "render") as render:
                with self.assertRaisesRegex(ValueError, "20 million pixels"):
                    interpret_document(Mock(), path, annotations=[{}])
                render.assert_not_called()

            with patch.object(pdfium.PdfPage, "render", side_effect=RuntimeError("render probe")) as render:
                with self.assertRaisesRegex(RuntimeError, "render probe"):
                    interpret_document(Mock(), path, width=128, annotations=[{}])
                scale = render.call_args.kwargs["scale"]
                self.assertGreaterEqual(scale * 10, 128)
                self.assertLessEqual(scale * scale * 100_000, 28_000_001)

    def test_surround_filter(self):
        for value in [0, 120, 255]:
            self.assertFalse(possible_surround(np.full((256, 256), value, np.uint8)))
        frame = np.full((512, 512), 60, np.uint8)
        frame[150:310, 133:253] = 255
        self.assertTrue(possible_surround(frame))

    def test_scan_source_and_no_upsampling(self):
        try:
            import pypdfium2 as pdfium
        except ImportError:
            self.skipTest("PDF extra not installed")
        scan = Image.new("RGB", (512, 384), "black")
        ImageDraw.Draw(scan).rectangle((164, 60, 339, 259), fill="white")
        data = io.BytesIO()
        scan.save(data, format="PDF", resolution=144)
        pdf = pdfium.PdfDocument(data.getvalue())
        page = pdf[0]
        try:
            original = np.empty((180, 240), np.uint8)
            detail = render_detail(page, original, (150, 200))
            self.assertEqual((384, 512), detail.shape)
            self.assertGreater(detail[185, 194], 245)
            self.assertLess(detail[20, 122], 10)
            self.assertIs(render_detail(page, detail, (150, 200)), detail)
            self.assertIs(render_detail(page, original, (175, 200)), original)
        finally:
            page.close()
            pdf.close()

    def test_deferred_scan_uses_its_own_page_and_only_when_requested(self):
        try:
            import_module("pypdfium2")
        except ImportError:
            self.skipTest("PDF extra not installed")
        from pathlib import Path
        from tempfile import TemporaryDirectory
        from types import SimpleNamespace
        from unittest.mock import patch

        from sheet_music_recognition.reader import Interpreter

        engine = Interpreter.__new__(Interpreter)
        engine.paper_whitening = SimpleNamespace(correct=lambda *args: None)
        engine._validate_decode_context = lambda *args: None

        samples = []
        next_prediction = Event()
        detail_finished = Event()

        def predict(gray):
            if gray.min() == 255:
                next_prediction.set()
                self.assertTrue(detail_finished.wait(10), "Previous-page detail blocked by prediction")
            return np.zeros_like(gray)

        engine._predict_prepared_page = predict

        def decode(prepared, meter, key, index, instrument):
            if index == 0:
                self.assertTrue(next_prediction.wait(10))
                samples.append(prepared.original())
                detail_finished.set()
            return {"events": [], "score": {"notes": [], "measures": [], "keyChanges": [], "meterChanges": []}}

        engine._decode_page = decode
        Image.init()
        with TemporaryDirectory() as folder:
            path = Path(folder) / "scans.pdf"
            Image.new("RGB", (2600, 650), "black").save(
                path, save_all=True, append_images=[Image.new("RGB", (2600, 650), "white")])
            with patch("sheet_music_recognition._pdf_detail.render_detail", wraps=render_detail) as render:
                engine.interpret_document(path, annotations=[{}, {}], width=1024)
                self.assertEqual(1, render.call_count)
        self.assertEqual((650, 2600), samples[0].shape)
        self.assertLess(samples[0].max(), 10)

    def test_rotated_crop_uses_pillow_luminance_after_releasing_the_color_bitmap(self):
        try:
            import pypdfium2 as pdfium
        except ImportError:
            self.skipTest("PDF extra not installed")
        import gc
        import weakref
        from contextlib import closing
        from pathlib import Path
        from tempfile import TemporaryDirectory
        from unittest.mock import Mock, patch
        from sheet_music_recognition.reader import Interpreter

        Image.init()
        data = io.BytesIO()
        scan = Image.new("RGB", (100, 180), "#115580")
        ImageDraw.Draw(scan).rectangle((20, 40, 42, 80), fill="#ed3b63")
        scan.save(data, format="PDF", resolution=72)
        engine = Interpreter.__new__(Interpreter)
        with TemporaryDirectory() as folder:
            path = Path(folder) / "crop.pdf"
            with closing(pdfium.PdfDocument(data.getvalue())) as pdf, closing(pdf[0]) as page:
                page.set_cropbox(10, 10, 70, 160)
                page.set_rotation(90)
                pdf.save(path)
            with closing(pdfium.PdfDocument(path)) as pdf, closing(pdf[0]) as page:
                with closing(page.render(scale=2400 / page.get_width())) as bitmap, bitmap.to_pil() as image:
                    expected = image.convert("L")

            bitmaps = []
            render = pdfium.PdfPage.render

            def observe(page, **options):
                result = render(page, **options)
                bitmaps.append((result.mode, weakref.ref(result)))
                return result

            def consume(image, width):
                self.assertEqual(image.mode, "L")
                gc.collect()
                self.assertIsNone(bitmaps[-1][1]())
                self.assertEqual(image.size, expected.size)
                self.assertEqual(image.tobytes(), expected.tobytes())
                raise RuntimeError("stop before prediction")

            with patch.object(pdfium.PdfPage, "render", observe), patch(
                    "sheet_music_recognition.reader.recognition_grayscale", side_effect=consume):
                with self.assertRaisesRegex(ValueError, "out of range"):
                    engine.interpret_document(path, pages=[2])
                self.assertFalse(bitmaps)
                with self.assertRaisesRegex(RuntimeError, "stop before prediction"):
                    engine.interpret_document(path, width=512, annotations=[{}])
                self.assertEqual(len(bitmaps), 1)
                self.assertEqual(bitmaps[0][0], "RGBX")

            with patch.object(pdfium.PdfPage, "render", side_effect=RuntimeError("preview unavailable")):
                with self.assertRaisesRegex(RuntimeError, "preview unavailable"):
                    engine.interpret_document(path, width=512, annotations=[{}])

            # A custom interpreter still receives the ordinary external RGB preview.
            external = Mock()
            modes = []

            def custom(image, **options):
                modes.append(image.mode)
                raise RuntimeError("custom reader")

            external.interpret.side_effect = custom
            from sheet_music_recognition.document import interpret_document
            with self.assertRaisesRegex(RuntimeError, "custom reader"):
                interpret_document(external, path, annotations=[{}])
            self.assertEqual(modes, ["RGB"])
