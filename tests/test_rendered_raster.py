# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""A page-rendering adapter must leave ownership with the original document."""

import hashlib
from pathlib import Path
import tempfile
import unittest
from unittest.mock import Mock

from PIL import Image

from sheet_music_recognition.clock_context import bind_document, unavailable
from sheet_music_recognition.document import interpret_document


class RenderedRasterTest(unittest.TestCase):
    def test_png_binds_by_default_and_can_defer_to_enclosing_page(self):
        def recognize(image, **options):
            self.assertEqual(("PNG", (96, 64)), (image.format, image.size))
            context = unavailable(0, 0, 0)
            context["origin"].update(
                width=image.width,
                height=image.height,
                rasterSha256=hashlib.sha256(image.tobytes()).hexdigest(),
            )
            return dict(
                score=dict(notes=[], measures=[], rests=[], clockContextSource=context),
                events=[],
            )

        engine = Mock()
        engine.interpret.side_effect = recognize
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "page.png"
            with Image.new("L", (96, 64), 245) as image:
                image.save(path)
                raster = hashlib.sha256(image.tobytes()).hexdigest()
            png = hashlib.sha256(path.read_bytes()).hexdigest()
            direct = interpret_document(engine, path)["pages"][0]["score"][
                "clockContextSource"
            ]
            deferred = interpret_document(engine, path, _rendered_raster=True)["pages"][
                0
            ]["score"]["clockContextSource"]

        self.assertEqual(png, direct["origin"]["documentSha256"])
        self.assertEqual(0, direct["origin"]["physicalPageIndex"])
        self.assertEqual(1, direct["origin"]["physicalPageCount"])
        self.assertEqual("", deferred["origin"]["documentSha256"])
        original = hashlib.sha256(b"enclosing document").hexdigest()
        bound = bind_document(deferred, 0, 0, 0, original, 3, 6)
        self.assertEqual(original, bound["origin"]["documentSha256"])
        self.assertEqual(3, bound["origin"]["physicalPageIndex"])
        self.assertEqual(6, bound["origin"]["physicalPageCount"])
        for source in direct, deferred, bound:
            self.assertEqual(raster, source["origin"]["rasterSha256"])
        with self.assertRaisesRegex(ValueError, "Foreign source"):
            bind_document(direct, 0, 0, 0, original, 3, 6)

    def test_pdf_cannot_defer_document_binding(self):
        engine = Mock()
        pdf = Path(__file__).parent / "fixtures" / "synthetic-scanned-tab.pdf"
        with self.assertRaisesRegex(ValueError, "Rendered page must be a raster"):
            interpret_document(engine, pdf, _rendered_raster=True)
        engine.interpret.assert_not_called()
