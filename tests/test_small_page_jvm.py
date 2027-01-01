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
        engine.jar = Path("interpreter.jar")
        calls = []
        closed = []

        @contextmanager
        def pipe(_java, _jar):
            try:
                yield calls.append, lambda args, pixels: calls.append((args, pixels))
            finally:
                closed.append(True)

        with (patch.object(reader, "java_executable", return_value="java"),
              patch.object(reader, "ready_page_decoder", return_value=nullcontext(None)),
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
                launch.assert_called_once()
            self.assertEqual([True], closed)
            self.assertFalse(engine._try_reusable_decoder(["outside"], 450_000))
        self.assertEqual([(["first"], 450_000), (["second"], 450_000)], calls)

    def test_reusable_decoder_releases_the_archive_after_its_first_response(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine.jar = Path("interpreter.jar")
        archive = ["java", "-Xmx1g", "-Xshare:on", "-XX:SharedArchiveFile=test.jsa"]
        events = []

        @contextmanager
        def ready(jar, pixels, *, short_tier):
            self.assertEqual((engine.jar, 450_000, False), (jar, pixels, short_tier))
            events.append("lease")
            try:
                yield archive
            finally:
                events.append("release")

        @contextmanager
        def pipe(java, _jar):
            self.assertEqual(archive, java)
            try:
                yield None, lambda args, _pixels: events.append(args[0])
            finally:
                events.append("close")

        with (patch.object(reader, "ready_page_decoder", side_effect=ready),
              patch.object(document, "_decoder_pipe", side_effect=pipe)):
            with engine.reuse_decoder():
                self.assertTrue(engine._try_reusable_decoder(["first"], 450_000))
                self.assertEqual(["lease", "first", "release"], events)
                self.assertTrue(engine._try_reusable_decoder(["second"], 650_000))
                self.assertEqual(["lease", "first", "release", "second"], events)
        self.assertEqual(["lease", "first", "release", "second", "close"], events)

    def test_failed_reusable_decoder_retries_the_same_page_and_reopens(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine.jar = Path("interpreter.jar")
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
              patch.object(reader, "ready_page_decoder", return_value=nullcontext(None)),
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

    def test_finished_ocr_launches_one_decoder_while_prediction_is_pending(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine.jar = Path("interpreter.jar")
        gray = np.full((16, 32), 255, np.uint8)
        engine.paper_whitening = SimpleNamespace(correct=Mock())

        def run_page(_arguments, _pixels):
            pass

        for startup_fails in (False, True):
            with self.subTest(startup_fails=startup_fails):
                started = Event()

                def predict(image):
                    self.assertIs(image, gray)
                    self.assertTrue(started.wait(5))
                    return np.zeros_like(image)

                @contextmanager
                def pipe(_java, _jar):
                    started.set()
                    if startup_fails:
                        raise OSError("startup failed")
                    yield Mock(), run_page

                with (patch.object(engine, "predict", side_effect=predict),
                      patch.object(engine, "_read_annotations", return_value={"words": []}),
                      patch.object(engine, "_decode_page", return_value="score") as decode,
                      patch.object(reader, "grayscale", return_value=gray),
                      patch.object(reader, "ready_page_decoder", return_value=nullcontext(["java"])),
                      patch.object(reader, "write_page"),
                      patch.object(reader, "_write_decoder_raster", return_value=None),
                      patch.object(document, "_decoder_pipe", side_effect=pipe) as launch):
                    self.assertEqual("score", engine.interpret(None))
                launch.assert_called_once()
                self.assertIs(None if startup_fails else run_page,
                              decode.call_args.kwargs.get("run_decoder"))

    def test_medium_page_starts_decoder_without_sending_a_geometry_packet(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine.jar = Path("interpreter.jar")
        prepared = object()
        gray = SimpleNamespace(size=1_179_648)
        send, run = Mock(), Mock()

        def prepare(_image, _width, _annotations, *, prepare_geometry, start_decoder):
            start_decoder(gray.size)
            prepare_geometry(gray, None, None)
            return prepared

        with (patch.object(engine, "_prepare_page", side_effect=prepare),
              patch.object(engine, "_decode_page", return_value="score") as decode,
              patch.object(reader, "ready_page_decoder", return_value=nullcontext(["java"])) as ready,
              patch.object(document, "_decoder_pipe", return_value=nullcontext((send, run))) as launch,
              patch.object(reader, "write_page") as write_page):
            self.assertEqual("score", engine.interpret(None))
        ready.assert_called_once_with(engine.jar, gray.size)
        launch.assert_called_once_with(["java"], engine.jar)
        send.assert_not_called()
        write_page.assert_not_called()
        self.assertIs(run, decode.call_args.kwargs["run_decoder"])

    def test_large_automatic_review_uses_one_decoder_without_a_warm_archive(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine.jar = Path("interpreter.jar")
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
        engine.jar = Path("interpreter.jar")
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

    def test_failed_geometry_pipe_reuses_the_prepared_page_for_ordinary_decode(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine.jar = Path("interpreter.jar")
        prepared = object()
        sent = []
        calls = []

        def prepare(_image, _width, _annotations, *, prepare_geometry, start_decoder):
            prepare_geometry(SimpleNamespace(size=200), None, SimpleNamespace(changed=False))
            return prepared

        def failed_pipe(_args, _pixels):
            raise document._DecoderPipeError("pipe closed")

        def decode(page, *_args, run_decoder=None):
            self.assertIs(page, prepared)
            calls.append(run_decoder)
            if run_decoder is not None:
                run_decoder([], 200)
            return "ordinary score"

        with (patch.object(engine, "_prepare_page", side_effect=prepare) as predict,
              patch.object(engine, "_decode_page", side_effect=decode),
              patch.object(reader, "ready_page_decoder", return_value=nullcontext(["java"])),
              patch.object(reader, "write_page"),
              patch.object(document, "_decoder_pipe",
                           return_value=nullcontext((sent.append, failed_pipe)))):
            self.assertEqual("ordinary score", engine.interpret(None))
        predict.assert_called_once()
        self.assertEqual([failed_pipe, None], calls)
        self.assertEqual(1, len(sent))
        self.assertEqual("", sent[0][1])

    def test_exited_decoder_pipe_accepts_windows_invalid_argument_at_cleanup(self):
        stdin = Mock()
        stdin.flush.side_effect = OSError(EINVAL, "Invalid argument")
        stdin.close.side_effect = OSError(EINVAL, "Invalid argument")
        child = SimpleNamespace(stdin=stdin, stdout=Mock(), wait=Mock(), poll=Mock(return_value=1), returncode=1)

        def launch(_command, *, stdin, stdout, stderr):
            stderr.write(b"HotSpot startup failed")
            return nullcontext(child)

        with patch.object(document.subprocess, "Popen", side_effect=launch):
            with document._decoder_pipe(["java"], Path("interpreter.jar")) as (_, decode):
                with self.assertRaisesRegex(document._DecoderPipeError, "HotSpot startup failed"):
                    decode(("page", "output"), 200)
        child.wait.assert_called_once()

    def test_stalled_pipe_decoder_is_terminated_at_the_page_deadline(self):
        command = [sys.executable, "-c", "import time; time.sleep(60)"]
        with patch.object(document, "decoder_timeout_seconds", return_value=.1) as deadline:
            with document._decoder_pipe(command, Path("interpreter.jar")) as (_, decode):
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
        with (patch.object(runtime, "small_page_jvm_args", return_value=()),
              patch.object(runtime.subprocess, "run") as launch):
            for pixels in (2048 * 2898, 20_000_000):
                runtime.run_page_decoder("java", "decoder.jar", pixels, ["page", "output"])
                self.assertEqual(600, launch.call_args.kwargs["timeout"])

    def test_archive_launch_uses_the_same_deadline_and_validates_size_first(self):
        with (tempfile.TemporaryDirectory() as profile,
              patch.dict(runtime.os.environ, {"LOCALAPPDATA": profile}),
              patch.object(runtime, "small_page_jvm_args", return_value=("-Xshare:on",)),
              patch.object(runtime, "_class_archive_slot", return_value=nullcontext(None)),
              patch.object(runtime.subprocess, "run") as launch):
            runtime.run_page_decoder("java", "decoder.jar", 300_000, ["page", "output"])
            self.assertEqual(600, launch.call_args.kwargs["timeout"])
            with self.assertRaises(ValueError):
                runtime.run_page_decoder("java", "decoder.jar", 0, ["page", "output"])
            launch.assert_called_once()

    def test_archive_trains_after_first_read_and_a_bad_archive_retries_once(self):
        with tempfile.TemporaryDirectory() as folder:
            cache = Path(folder)
            java = cache / "bin" / "java.exe"
            stock = java.parent / "server" / "classes.jsa"
            stock.parent.mkdir(parents=True)
            stock.touch()
            calls = []
            good = SimpleNamespace(returncode=0)
            bad = SimpleNamespace(returncode=1)

            def launch(_command, options=()):
                calls.append(options)
                if options and options[-1].startswith("-XX:ArchiveClassesAtExit="):
                    Path(options[-1].split("=", 1)[1]).touch()
                if options and options[-1].startswith("-XX:SharedArchiveFile="):
                    return bad
                return good

            with patch.object(runtime, "_run_java", side_effect=launch):
                for _ in range(4):
                    self.assertIs(good, runtime._use_or_train_archive([], java, cache, "key"))
            self.assertEqual((), calls[0])
            self.assertTrue(calls[1][-1].startswith("-XX:ArchiveClassesAtExit="))
            self.assertTrue(calls[2][-1].startswith("-XX:SharedArchiveFile="))
            self.assertEqual([(), ()], calls[3:])

    def test_single_page_tier_never_expands_archive_or_reusable_decoder_eligibility(self):
        with tempfile.TemporaryDirectory() as folder:
            home = Path(folder)
            java = home / "bin" / "java.exe"
            pixels = 2048 * 1024
            with patch.object(runtime.sys, "platform", "win32"), patch.dict(
                    runtime.os.environ, {"LOCALAPPDATA": folder}, clear=True):
                for build in runtime._SINGLE_PAGE_BUILDS:
                    (home / "release").write_text("\n".join(build), encoding="utf-8")
                    self.assertEqual(("-XX:TieredStopAtLevel=1",), runtime.single_page_jvm_args(java, pixels))
                    self.assertEqual((), runtime.small_page_jvm_args(java, pixels))
                    with patch.object(runtime, "_archive_marked_ready", side_effect=AssertionError), \
                            patch.object(runtime, "_run_java") as run:
                        runtime.run_page_decoder(java, "reader.jar", pixels, [])
                        self.assertIn("-XX:TieredStopAtLevel=1", run.call_args.args[0])
                        with runtime.ready_page_decoder("reader.jar", pixels, short_tier=False) as command:
                            self.assertIsNone(command)
                    self.assertFalse(runtime.single_page_jvm_args(java, runtime._SINGLE_PAGE_MAX_PIXELS + 1))
                    for key in ("_JAVA_OPTIONS", "JDK_JAVA_OPTIONS", "JAVA_TOOL_OPTIONS"):
                        with patch.dict(runtime.os.environ, {key: "-Xmx512m"}):
                            self.assertFalse(runtime.single_page_jvm_args(java, pixels))
                (home / "release").write_text('IMPLEMENTOR="unqualified"', encoding="utf-8")
                self.assertFalse(runtime.single_page_jvm_args(java, pixels))

    def test_review_pipe_uses_the_same_single_page_options(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine.jar = Path("reader.jar")
        engine._retry_uncertain = True
        gray = SimpleNamespace(shape=(1024, 2048), size=1024 * 2048)
        prepared = SimpleNamespace(gray=gray, annotations={})
        with (patch.object(engine, "_prepare_page", return_value=prepared),
              patch.object(engine, "_decode_page", return_value="score"),
              patch.object(reader, "java_executable", return_value="java"),
              patch.object(reader, "single_page_jvm_args", return_value=("-XX:TieredStopAtLevel=1",)) as tier,
              patch.object(document, "_decoder_pipe", return_value=nullcontext((Mock(), Mock()))) as launch):
            engine.interpret(None)
        tier.assert_called_once_with("java", gray.size)
        launch.assert_called_once_with(["java", "-Xmx1g", "-XX:TieredStopAtLevel=1"], engine.jar)

    def test_only_short_runs_on_the_qualified_runtime_use_first_tier(self):
        with tempfile.TemporaryDirectory() as folder:
            home = Path(folder)
            java = home / "bin" / "java.exe"
            with patch.object(runtime.sys, "platform", "win32"), patch.dict(runtime.os.environ, clear=True):
                self.assertEqual((), runtime.small_page_jvm_args(java, 483_328))
                (home / "release").write_text(
                    'IMPLEMENTOR="JetBrains s.r.o."\n'
                    'JAVA_RUNTIME_VERSION="21.0.10+-14961533-b1163.108"\n',
                    encoding="utf-8",
                )
                self.assertEqual(("-XX:TieredStopAtLevel=1",), runtime.small_page_jvm_args(java, 500_000))
                self.assertEqual(("-XX:TieredStopAtLevel=1",), runtime.small_page_jvm_args(java, 1_200_000))
                self.assertEqual((), runtime.small_page_jvm_args(java, 1_200_001))
                with patch.dict(runtime.os.environ, {"JAVA_TOOL_OPTIONS": "-XX:TieredStopAtLevel=3"}):
                    self.assertEqual((), runtime.small_page_jvm_args(java, 483_328))
                (home / "release").write_text('IMPLEMENTOR="JetBrains s.r.o."\n', encoding="utf-8")
                self.assertEqual((), runtime.small_page_jvm_args(java, 483_328))

    def test_medium_page_uses_short_compiler_without_training_an_archive(self):
        with (tempfile.TemporaryDirectory() as profile,
              patch.dict(runtime.os.environ, {"LOCALAPPDATA": profile}),
              patch.object(runtime, "small_page_jvm_args", return_value=("-XX:TieredStopAtLevel=1",)),
              patch.object(runtime, "_run_java") as run,
              patch.object(runtime, "_run_with_class_archive") as archive):
            runtime.run_page_decoder("java", "decoder.jar", 1_179_648, ["page", "score", "4", "4", "0"])
        run.assert_called_once_with(
            ["java", "-Xmx1g", "-XX:TieredStopAtLevel=1", "-jar", "decoder.jar", "page", "score", "4", "4", "0"],
            timeout=600)
        archive.assert_not_called()

    def test_medium_page_reuses_only_a_matching_ready_archive_and_retries_failure(self):
        with tempfile.TemporaryDirectory() as profile:
            cache = Path(profile) / "ScoreReader" / "cds-v1"
            cache.mkdir(parents=True)
            state = cache / "state"
            java = Path(profile) / "bin" / "java.exe"
            jvm = ("-XX:TieredStopAtLevel=1",)
            options = ("-Xshare:on", "-XX:SharedArchiveFile=test.jsa")
            good = SimpleNamespace(returncode=0)
            bad = SimpleNamespace(returncode=1)
            args = ["page", "score", "4", "4", "0"]
            command = [java, "-Xmx1g", *jvm, "-jar", "decoder.jar", *args]
            for saved, launches in (("stale:ready", [()]), ("key:ready", [options, ()])):
                with self.subTest(saved=saved):
                    state.write_text(saved, encoding="ascii")
                    with (patch.dict(runtime.os.environ, {"LOCALAPPDATA": profile}),
                          patch.object(runtime, "small_page_jvm_args", return_value=jvm),
                          patch.object(runtime, "_class_archive_slot", return_value=nullcontext((java, "key"))),
                          patch.object(runtime, "_archive_arguments", return_value=options),
                          patch.object(runtime, "_run_java", side_effect=lambda _, flags=(), **kwargs: bad if flags else good) as run):
                        self.assertIs(good, runtime.run_page_decoder(java, "decoder.jar", 1_179_648, args))
                    self.assertEqual([(command, flags) if flags else (command,) for flags in launches],
                                     [call.args for call in run.call_args_list])
                    self.assertEqual(saved, state.read_text(encoding="ascii"))


    def test_only_one_shot_worker_can_start_early_on_a_medium_page(self):
        with (tempfile.TemporaryDirectory() as profile,
              patch.dict(runtime.os.environ, {"LOCALAPPDATA": profile}),
              patch.object(runtime.sys, "platform", "win32"),
              patch.object(runtime, "_archive_marked_ready", return_value=True),
              patch.object(runtime, "java_executable", return_value="java"),
              patch.object(runtime, "small_page_jvm_args", return_value=("-XX:TieredStopAtLevel=1",)),
              patch.object(runtime, "_ready_class_archive",
                           return_value=nullcontext(("-Xshare:on",))) as lease):
            with runtime.ready_page_decoder("decoder.jar", 1_179_648) as options:
                self.assertEqual(["java", "-Xmx1g", "-XX:TieredStopAtLevel=1", "-Xshare:on"], options)
            with runtime.ready_page_decoder("decoder.jar", 1_179_648, short_tier=False) as options:
                self.assertIsNone(options)
            with runtime.ready_page_decoder("decoder.jar", 1_200_001) as options:
                self.assertIsNone(options)
            lease.assert_called_once()

    def test_requires_the_qualified_temurin_or_openjdk_descriptor(self):
        with tempfile.TemporaryDirectory() as folder:
            home = Path(folder)
            java = home / "bin" / "java.exe"
            with patch.object(runtime.sys, "platform", "win32"), patch.dict(runtime.os.environ, clear=True):
                for descriptor in (
                    'IMPLEMENTOR="Eclipse Adoptium"\nJAVA_RUNTIME_VERSION="17.0.20.1+1"\n',
                    'IMPLEMENTOR="Oracle Corporation"\nJAVA_VERSION="19.0.1"\nSOURCE=".:git:aa986c51a096"\n',
                ):
                    with self.subTest(descriptor=descriptor):
                        (home / "release").write_text(descriptor, encoding="utf-8")
                        self.assertEqual(("-XX:TieredStopAtLevel=1",), runtime.small_page_jvm_args(java, 135_000))
                (home / "release").write_text(
                    'IMPLEMENTOR="Oracle Corporation"\nJAVA_VERSION="19.0.1"\n', encoding="utf-8"
                )
                self.assertEqual((), runtime.small_page_jvm_args(java, 135_000))
