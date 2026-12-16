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

                def decode(args):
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

        def decode(args):
            Path(args[-1]).write_bytes(b"")
            Path(args[1]).write_text(json.dumps({"cropRequest": [32, 48]}))

        with self.assertRaisesRegex(ValueError, "Invalid crop dimensions"):
            engine._decode_page(prepared, (4, 4), 0, None, None, run_decoder=decode)
