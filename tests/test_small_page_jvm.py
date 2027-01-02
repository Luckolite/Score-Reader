# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import tempfile
import subprocess
import sys
import unittest
from contextlib import contextmanager, nullcontext
from errno import EINVAL
from pathlib import Path
from threading import Event
from types import SimpleNamespace
from unittest.mock import Mock, patch

import numpy as np

from sheet_music_recognition import document, reader, runtime


class SmallPageJvmTest(unittest.TestCase):
    def test_reusable_decoder_is_lazy_and_closes_after_nested_reads(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine.jar = Path("score-reader-core.jar")
        calls = []
        closed = []

        @contextmanager
        def pipe(_java, _jar):
            try:
                yield calls.append, lambda args, pixels: calls.append((args, pixels))
            finally:
                closed.append(True)

        with (patch.object(reader, "java_executable", return_value="java"),
              patch.object(document, "_decoder_pipe", side_effect=pipe) as launch):
            with engine.reuse_decoder() as scoped:
                self.assertIs(scoped, engine)
                launch.assert_not_called()
                self.assertTrue(engine._try_reusable_decoder(["first"], 450_000))
                with engine.reuse_decoder():
                    self.assertTrue(engine._try_reusable_decoder(["second"], 450_000))
                self.assertFalse(closed)
                with document._document_page_decoder(engine) as decode:
                    self.assertIs(decode.__self__, engine)
                launch.assert_called_once_with(["java", "-Xmx1g"], engine.jar)
            self.assertEqual([True], closed)
            self.assertFalse(engine._try_reusable_decoder(["outside"], 450_000))
        self.assertEqual([(["first"], 450_000), (["second"], 450_000)], calls)

    def test_failed_reusable_decoder_retries_the_same_page_and_reopens(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine.jar = Path("score-reader-core.jar")
        engine.model_sha256 = "model"
        gray = SimpleNamespace(size=200, shape=(10, 20))
        paper = SimpleNamespace(
            changed=False, raw_sha256="raw", decoder_sha256="raw", decoder_gray=gray
        )
        prepared = reader._PreparedPage(gray, None, {}, paper)
        packet_log = []
        closed = []

        def worker(arguments, _pixels):
            packet_log.append(("worker", arguments))
            if len(packet_log) == 1:
                raise document._DecoderPipeError("worker exited")
            Path(arguments[1]).write_text('{"events": []}', encoding="utf-8")

        def ordinary(_java, _jar, _pixels, arguments):
            packet_log.append(("ordinary", arguments))
            Path(arguments[1]).write_text('{"events": []}', encoding="utf-8")
            return SimpleNamespace(returncode=0)

        @contextmanager
        def pipe(_java, _jar):
            try:
                yield None, worker
            finally:
                closed.append(True)

        with (patch.object(reader, "java_executable", return_value="java"),
              patch.object(document, "_decoder_pipe", side_effect=pipe) as launch,
              patch.object(reader, "write_page"),
              patch.object(reader, "run_page_decoder", side_effect=ordinary)):
            with engine.reuse_decoder():
                first = engine._decode_page(prepared, (4, 4), 0, None, None)
                second = engine._decode_page(prepared, (4, 4), 0, None, None)
                self.assertEqual(first, second)
                self.assertEqual(2, launch.call_count)
                self.assertEqual([True], closed)
            self.assertEqual([True, True], closed)
        self.assertEqual(["worker", "ordinary", "worker"], [kind for kind, _ in packet_log])
        self.assertEqual(packet_log[0][1], packet_log[1][1])

    def test_ocr_and_prediction_can_overlap_without_starting_a_speculative_jvm(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine.paper_whitening = SimpleNamespace(correct=Mock())
        gray = np.full((16, 32), 255, np.uint8)
        ocr_started = Event()
        prediction_started = Event()

        def read_annotations(image, annotations):
            ocr_started.set()
            self.assertTrue(prediction_started.wait(5))
            return {"words": []}

        def predict(image):
            prediction_started.set()
            self.assertTrue(ocr_started.wait(5))
            return np.zeros_like(image)

        with (patch.object(engine, "predict", side_effect=predict),
              patch.object(engine, "_read_annotations", side_effect=read_annotations),
              patch.object(engine, "_decode_page", return_value="score") as decode,
              patch.object(reader, "recognition_grayscale", return_value=gray),
              patch.object(document, "_decoder_pipe") as launch):
            self.assertEqual("score", engine.interpret(None))
        launch.assert_not_called()
        decode.assert_called_once()
        self.assertNotIn("run_decoder", decode.call_args.kwargs)

    def test_automatic_review_does_not_take_over_an_existing_session_or_annotated_page(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine._retry_uncertain = True
        for pixels, annotations, owner, tabs in (
                (1_200_000, None, None, []),
                (2_000_000, {}, None, []),
                (2_000_000, None, "_decoder_scope", []),
                (2_000_000, None, "_inprocess_decoder", []),
                (2_000_000, None, None, [{"text": "7"}])):
            prepared = SimpleNamespace(gray=SimpleNamespace(shape=(1024, 2048), size=pixels),
                                       annotations={"tabWords": tabs})
            with (self.subTest(pixels=pixels, owner=owner, annotations=annotations, tabs=tabs),
                  patch.object(engine, "_decoder_scope", object() if owner == "_decoder_scope" else None,
                               create=True),
                  patch.object(engine, "_inprocess_decoder", object() if owner == "_inprocess_decoder" else None,
                               create=True),
                  patch.object(engine, "_prepare_page", return_value=prepared),
                  patch.object(engine, "_decode_page", return_value="score") as decode,
                  patch.object(document, "_decoder_pipe") as launch):
                self.assertEqual("score", engine.interpret(None, annotations=annotations))
                launch.assert_not_called()
                self.assertNotIn("run_decoder", decode.call_args.kwargs)

    def test_large_automatic_review_uses_one_decoder(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine.jar = Path("score-reader-core.jar")
        engine._retry_uncertain = True
        gray = SimpleNamespace(shape=(1024, 2048), size=1024 * 2048)
        prepared = SimpleNamespace(gray=gray, annotations={})
        send, run = Mock(), Mock()

        with (patch.object(engine, "_prepare_page", return_value=prepared),
              patch.object(engine, "_decode_page", return_value="score") as decode,
              patch.object(reader, "java_executable", return_value="java"),
              patch.object(document, "_decoder_pipe", return_value=nullcontext((send, run))) as launch):
            self.assertEqual("score", engine.interpret(None))
        launch.assert_called_once_with(["java", "-Xmx1g"], engine.jar)
        send.assert_not_called()
        self.assertIs(run, decode.call_args.kwargs["run_decoder"])

    def test_failed_large_review_pipe_preserves_the_prepared_page(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine.jar = Path("score-reader-core.jar")
        engine._retry_uncertain = True
        gray = SimpleNamespace(shape=(1024, 2048), size=1024 * 2048)
        prepared = SimpleNamespace(gray=gray, annotations={})

        with (patch.object(engine, "_prepare_page", return_value=prepared) as prepare,
              patch.object(engine, "_decode_page", return_value="score") as decode,
              patch.object(reader, "java_executable", return_value="java"),
              patch.object(document, "_decoder_pipe", side_effect=OSError("failed"))):
            self.assertEqual("score", engine.interpret(None))
        prepare.assert_called_once()
        self.assertIs(prepared, decode.call_args.args[0])
        self.assertNotIn("run_decoder", decode.call_args.kwargs)

    def test_failed_review_request_reuses_the_prepared_page_for_ordinary_decode(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine.jar = Path("score-reader-core.jar")
        engine._retry_uncertain = True
        prepared = SimpleNamespace(gray=SimpleNamespace(shape=(1024, 2048), size=1024 * 2048), annotations={})
        failed = Mock(side_effect=document._DecoderPipeError("pipe closed"))

        def decode(page, *_args, run_decoder=None):
            self.assertIs(page, prepared)
            if run_decoder is not None:
                run_decoder([], page.gray.size)
            return "ordinary score"

        with (patch.object(engine, "_prepare_page", return_value=prepared) as predict,
              patch.object(engine, "_decode_page", side_effect=decode),
              patch.object(reader, "java_executable", return_value="java"),
              patch.object(document, "_decoder_pipe", return_value=nullcontext((Mock(), failed)))):
            self.assertEqual("ordinary score", engine.interpret(None))
        predict.assert_called_once()
        failed.assert_called_once()

    def test_exited_decoder_pipe_accepts_windows_invalid_argument_at_cleanup(self):
        stdin = Mock()
        stdin.flush.side_effect = OSError(EINVAL, "Invalid argument")
        stdin.close.side_effect = OSError(EINVAL, "Invalid argument")
        child = SimpleNamespace(stdin=stdin, stdout=Mock(), wait=Mock(), poll=Mock(return_value=1), returncode=1)

        def launch(_command, *, stdin, stdout, stderr):
            stderr.write(b"HotSpot startup failed")
            return nullcontext(child)

        with patch.object(document.subprocess, "Popen", side_effect=launch):
            with document._decoder_pipe(["java"], Path("score-reader-core.jar")) as (_, decode):
                with self.assertRaisesRegex(document._DecoderPipeError, "HotSpot startup failed"):
                    decode(("page", "output"), 200)
        child.wait.assert_called_once()

    def test_stalled_pipe_decoder_is_terminated_at_the_page_deadline(self):
        command = [sys.executable, "-c", "import time; time.sleep(60)"]
        with patch.object(document, "decoder_timeout_seconds", return_value=.1) as deadline:
            with document._decoder_pipe(command, Path("score-reader-core.jar")) as (_, decode):
                with self.assertRaises(subprocess.TimeoutExpired):
                    decode(("page", "output"), 18_000_000)
        deadline.assert_called_once_with(18_000_000, 1)

    def test_page_deadline_covers_document_pipe_and_ordinary_launch(self):
        child = Mock()
        child.stdout.read.return_value = b"\x01"
        with (patch.object(document.subprocess, "Popen", return_value=nullcontext(child)),
              patch.object(document, "Timer") as timer):
            with document._decoder_pipe(["java"], Path("decoder.jar")) as (_, decode):
                decode(("page", "output"), 2048 * 2898)
            self.assertEqual(600, timer.call_args.args[0])
            timer.return_value.cancel.assert_called_once()
        with patch.object(runtime.subprocess, "run") as launch:
            for pixels in (200, 500_000, 1_200_000, 2048 * 2898, 20_000_000):
                runtime.run_page_decoder("java", "decoder.jar", pixels, ["page", "output"])
                launch.assert_called_once_with(["java", "-Xmx1g", "-jar", "decoder.jar", "page", "output"],
                                               capture_output=True, text=True, timeout=600)
                launch.reset_mock()
            for pixels in (0, -1, True, 20_000_001):
                with self.assertRaises(ValueError):
                    runtime.run_page_decoder("java", "decoder.jar", pixels, [])
            launch.assert_not_called()

    def test_launch_does_not_probe_vendor_metadata_or_write_to_the_user_profile(self):
        with (tempfile.TemporaryDirectory() as folder,
              patch.dict(runtime.os.environ, {"LOCALAPPDATA": folder, "JAVA_HOME": folder}),
              patch.object(runtime.subprocess, "run") as launch):
            home = Path(folder)
            binary = home / "bin" / ("java.exe" if runtime.os.name == "nt" else "java")
            binary.parent.mkdir()
            binary.touch()
            self.assertEqual(str(binary), runtime.java_executable())
            with patch.object(Path, "read_text", side_effect=AssertionError("Unexpected metadata read")):
                runtime.run_page_decoder(str(binary), "score reader.jar", 250_000, ["page", "output"])
            launch.assert_called_once_with([str(binary), "-Xmx1g", "-jar", "score reader.jar", "page", "output"],
                                           capture_output=True, text=True, timeout=600)
            self.assertEqual([binary.parent], list(home.iterdir()))
