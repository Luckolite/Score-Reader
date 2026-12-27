# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Offline backend and decoder contracts. Uses packaged weights and synthetic inputs."""

import json
from pathlib import Path
import unittest
from unittest.mock import patch

import numpy as np
from PIL import Image

from sheet_music_recognition import reader as R
from sheet_music_recognition.v11print import Backend, Reader11


class Echo:
    model_sha256 = Backend.model_sha256

    def segment(self, tiles):
        assert (
            tiles.dtype == np.float32
            and tiles.shape[1:] == (1, 320, 320)
            and 1 <= len(tiles) <= 8
        )
        return (tiles[:, 0] % 6).astype(np.uint8)

    def shading(self, x, classes):
        self.context = classes.copy()
        return x[:, :1].copy(), x[:, 1:].copy()


class PrintContracts(unittest.TestCase):
    def test_cpu_session_bounds_each_convolution_and_keeps_tile_order(self):
        class Session:
            def run(self, outputs, inputs):
                tile = inputs["tile"]
                assert tile.shape == (1, 1, 320, 320)
                scores = np.arange(6)[None, :, None, None] == tile
                return (scores,)

        backend = Backend.__new__(Backend)
        backend.defaults = {}
        backend.session = Session()
        order = np.array([4, 2, 0, 5, 3, 1, 0, 2], dtype=np.float32)
        tiles = np.broadcast_to(order[:, None, None, None], (8, 1, 320, 320))
        labels = backend.segment(tiles)
        self.assertEqual(labels.dtype, np.uint8)
        np.testing.assert_array_equal(labels, tiles[:, 0])

    def test_isolated_frets_require_six_string_rules(self):
        from sheet_music_recognition.v11print.digits import numerals

        with Image.open(Path(__file__).parent / "fixtures/synthetic-scanned-tab.png") as image:
            for width in (1200, 2048, 2160):
                gray = np.asarray(image.convert("L").resize((width, round(image.height * width / image.width))))
                words = sorted(numerals(gray), key=lambda w: w["left"])
                self.assertEqual(["0", "12", "7", "3"], [w["text"] for w in words])
                five_lines = gray[: round(.65 * len(gray))]
                self.assertEqual([], numerals(five_lines))


    def test_original_worker_and_cache(self):
        original = R.Interpreter
        r = object.__new__(original)
        r._model_path = Path("old")
        r._threads = 3
        self.assertTrue(r._cacheable_predictor())
        with patch.object(R, "Interpreter") as make:
            self.assertIs(r._new_review_worker(), make.return_value)
            make.assert_called_once_with(Path("old"), 3)

    def test_review_owns_state_and_shares_session(self):
        r = Reader11(Echo(), decoder=lambda *a: None)
        r.paper_whitening.uncertain_context = True
        other = r._new_review_worker()
        self.assertIs(other.runtime, r.runtime)
        self.assertIs(other._inprocess_decoder, r._inprocess_decoder)
        self.assertIsNot(other.paper_whitening, r.paper_whitening)
        self.assertFalse(hasattr(other.paper_whitening, "uncertain_context"))
        self.assertTrue(r._cacheable_predictor())
        image = np.arange(163 * 701, dtype=np.uint8).reshape(163, 701)
        self.assertTrue(np.array_equal(r._predict_review(other, image), image % 6))

    def test_shading_context(self):
        r = Reader11(Echo(), decoder=lambda *a: None)
        fields = np.ones((2, 40, 50), np.float32)
        labels = np.arange(2000, dtype=np.uint8).reshape(40, 50) % 6
        r.paper_whitening.labels = labels
        self.assertTrue(
            np.array_equal(np.stack(r.paper_whitening._inference(fields)), fields)
        )
        self.assertTrue(
            np.array_equal(r.runtime.context[0], np.eye(6)[labels].transpose(2, 0, 1))
        )
        r.paper_whitening.uncertain_context = True
        r.paper_whitening._inference(fields)
        self.assertFalse(r.runtime.context.any())

    def test_callback_handles_crop_without_java(self):
        calls = []

        def decoder(args, pixels):
            calls.append(args)
            self.assertTrue(Path(args[0]).is_file())
            if len(calls) == 1:
                width = 512
                self.assertEqual(pixels, 512 * 256)
                Path(args[-1]).write_bytes(b"\xff" * (width * 128))
                result = {"cropRequest": [width, 128]}
            else:
                self.assertIn(args[-2], ["--supply-auto-crop", "--supply-crop"])
                self.assertEqual(Path(args[-1]).stat().st_size, 32 + 512 * 128 * 2)
                result = {"events": [], "measureBeats": [], "cropAccepted": True}
            Path(args[1]).write_text(json.dumps(result), encoding="utf-8")

        r = Reader11(Echo(), decoder=decoder)
        with patch(
            "subprocess.Popen", side_effect=AssertionError("unexpected subprocess")
        ):
            page = r.interpret(Image.new("L", (512, 256), 255), width=512)
        self.assertEqual(len(calls), 2)
        self.assertEqual(page["modelSha256"], Backend.model_sha256)
        self.assertEqual(page["paperWhitening"]["policy"], "joint-paper")

    def test_configuration_rejections(self):
        backend = Echo()
        backend.model_sha256 = "0" * 64
        with self.assertRaises(ValueError):
            Reader11(backend, decoder=lambda *a: None)
        with self.assertRaises(ValueError):
            Reader11(Echo(), threads=0, decoder=lambda *a: None)
        with self.assertRaises(TypeError):
            Reader11(Echo(), decoder=True)
        with self.assertRaises(ValueError):
            Reader11(Echo(), model_path="extra", decoder=lambda *a: None)


    def test_bundled_network(self):
        import hashlib
        from tempfile import TemporaryDirectory
        model = Path(__file__).resolve().parents[1] / "models/printed-score-v11.onnx"
        self.assertEqual(hashlib.sha256(model.read_bytes()).hexdigest(), Backend.model_sha256)
        with TemporaryDirectory() as folder:
            wrong = Path(folder) / model.name
            wrong.write_bytes(b"not a model")
            with self.assertRaises(ValueError):
                Backend(wrong)
        net = Backend(model)
        batch = np.full((1, 1, 320, 320), 255, dtype=np.float32)
        labels = net.segment(batch)
        self.assertEqual(labels.shape, (1, 320, 320))
        self.assertTrue((labels < 6).all())
        fields = net.shading(np.zeros((1, 2, 16, 32), dtype=np.float32),
                             np.zeros((1, 6, 16, 32), dtype=np.float32))
        for field in fields:
            self.assertEqual(field.shape, (1, 1, 16, 32))
            self.assertTrue(np.isfinite(field).all())

    def test_accepted_grace_clock(self):
        from sheet_music_recognition.v11print.verify_grace import verify

        notes, events = [], []
        for bar in range(2):
            owner = len(notes) + 7
            for k in range(8):
                grace = 0 < k < 7
                lower = k < 4
                length = .8 / 6 if grace else 4 if k == 0 else 3.2
                start = (k - 1) * length if grace else 0 if k == 0 else .8
                notes.append(dict(measureIndex=bar, staffIndex=int(lower), staffCount=2,
                    positionInMeasure=.1 + .1 * k, pageY=.83 - .08 * k,
                    clefBottomDiatonic=18 if lower else 30, visualSize="FULL",
                    tupletDivisor=1, tupletNormalNotes=1, tiedFromPrevious=False,
                    boundaryTies=0, leadingRestBeats=0, followingRestBeats=0,
                    beamCount=int(grace), augmentationDots=0, stemDirection=1 if lower else -1,
                    unbeamedDurationBeats=0 if grace else 4, articulations=32768 if grace else 0))
                events.append(dict(sourceNoteIndex=len(events), measureIndex=bar,
                    staffIndex=int(lower), startBeat=4 * bar + start, durationBeats=length,
                    writtenPlacement=dict(onsetBeats=0, durationBeats=.5 if grace else 4,
                        principalIndex=owner if grace else -1, ordinal=k - 1 if grace else -1,
                        stealPercent=20 / 6 if grace else 0, afterGrace=False)))
        page = dict(score=dict(notes=notes, measures=[{}, {}], rests=[], multiRestGroups=[],
                        meterChanges=[dict(measureIndex=0, numerator=4, denominator=4)]),
                    crossStaffGrace={}, events=events, measureBeats=[4, 4], totalBeats=8)
        verify(page)
        events[1]["writtenPlacement"]["principalIndex"] = 0
        with self.assertRaises(ValueError):
            verify(page)
