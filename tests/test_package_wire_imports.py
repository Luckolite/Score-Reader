# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Wire utilities work without opening the recognition or export runtime."""

import importlib
from pathlib import Path
import subprocess
import sys
import unittest

import sheet_music_recognition


class PackageWireImportsTest(unittest.TestCase):
    def test_wire_imports_need_only_the_standard_library(self):
        code = """
import sys
import sheet_music_recognition as package
from sheet_music_recognition import (
    beam_source, clock_context, measure_continuations, multi_rest_wire,
    parenthesized_note_group, semantic_wire, tremolo_wire,
)
assert beam_source.empty(0)['groups'] == []
assert not {'numpy', 'PIL', 'sheet_music_recognition.reader',
            'sheet_music_recognition.audio', 'sheet_music_recognition.musicxml'} & sys.modules.keys()
assert set(package.__all__) <= set(dir(package))
"""
        src = str(Path(sheet_music_recognition.__file__).resolve().parents[1])
        code = f"import sys; sys.path.insert(0, {src!r})\n" + code
        result = subprocess.run([sys.executable, "-S", "-B", "-c", code],
                                capture_output=True, text=True, timeout=30)
        self.assertEqual(0, result.returncode, result.stderr)

    def test_public_package_aliases_do_not_import_recognition_on_initial_import(self):
        code = """
import sys
import score_reader
import sheet_interpreter
import sheet_music_recognition as core
for package in (score_reader, sheet_interpreter):
    assert package.__version__ == core.__version__
    assert set(core.__all__) <= set(dir(package))
assert not {'numpy', 'PIL', 'sheet_music_recognition.reader',
            'sheet_music_recognition.audio', 'sheet_music_recognition.musicxml'} & sys.modules.keys()
"""
        src = str(Path(sheet_music_recognition.__file__).resolve().parents[1])
        code = f"import sys; sys.path.insert(0, {src!r})\n" + code
        result = subprocess.run([sys.executable, "-S", "-B", "-c", code],
                                capture_output=True, text=True, timeout=30)
        self.assertEqual(0, result.returncode, result.stderr)

    def test_public_exports_and_console_entry_point(self):
        import score_reader
        import sheet_interpreter
        for module, name in (
            ("reader", "Interpreter"),
            ("musicxml", "write_musicxml"),
            ("audio", "write_mp3"),
        ):
            with self.subTest(name=name):
                expected = getattr(importlib.import_module(f"sheet_music_recognition.{module}"), name)
                for public in (sheet_music_recognition, score_reader, sheet_interpreter):
                    self.assertIs(expected, getattr(public, name))
        self.assertTrue(callable(importlib.import_module("score_reader.cli").main))
