# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Export validation must run before recognition or source/output mutation."""
import contextlib
import io
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

from sheet_music_recognition.cli import main


class CliAudioTest(unittest.TestCase):
    def test_decoder_timeout_reports_a_clean_cli_error(self):
        errors = io.StringIO()
        with patch('sys.argv', ['score-reader', 'score.pdf', '-o', 'out.json']), \
             patch('sheet_music_recognition.cli.Interpreter'), \
             patch('sheet_music_recognition.cli.interpret_document',
                   side_effect=subprocess.TimeoutExpired('java', 360)), \
             contextlib.redirect_stderr(errors):
            with self.assertRaises(SystemExit) as exit_code:
                main()
            self.assertEqual(1, exit_code.exception.code)
        self.assertEqual('Decoder timed out after 360 seconds\n', errors.getvalue())

    def reject(self, args, expected):
        errors = io.StringIO()
        with patch('sys.argv', ['sheet-music-recognition', *args]), \
             patch('sheet_music_recognition.cli.Interpreter') as engine, \
             contextlib.redirect_stderr(errors):
            with self.assertRaises(SystemExit) as exit_code:
                main()
            self.assertEqual(1, exit_code.exception.code)
            engine.assert_not_called()
        self.assertIn(expected, errors.getvalue())

    def test_empty_page_selection_does_not_read_the_whole_pdf(self):
        for pages in ('', '   '):
            with self.subTest(pages=pages):
                self.reject(['score.pdf', '--pages', pages, '-o', 'out.json'], '--pages')

    def test_mp3_cannot_overwrite_json(self):
        self.reject(['score.pdf', '-o', 'out.json', '--mp3', 'out.json'], 'different files')

    def test_mp3_cannot_overwrite_score(self):
        self.reject(['score.pdf', '-o', 'out.json', '--mp3', 'score.pdf'], 'input score')

    def test_outputs_cannot_replace_auxiliary_inputs(self):
        with TemporaryDirectory() as folder:
            data = Path(folder) / "data.json"
            data.write_bytes(b"[]")
            for option in ("--annotations", "--model"):
                with self.subTest(option=option):
                    self.reject(["score.pdf", "-o", str(data), option, str(data)], option[2:])
                    self.assertEqual(b"[]", data.read_bytes())

    def test_hard_links_do_not_bypass_output_checks(self):
        with TemporaryDirectory() as folder:
            score = Path(folder) / "score.pdf"
            alias = Path(folder) / "out.json"
            score.write_bytes(b"original")
            try:
                alias.hardlink_to(score)
            except OSError as error:
                self.skipTest(f"Hard links unavailable: {error}")
            self.reject([str(score), "-o", str(alias)], "input score")
            self.reject(["other.pdf", "-o", str(alias), "--midi", str(score)], "different files")
            self.assertEqual(b"original", score.read_bytes())

    def test_resolved_encoder_cannot_be_an_output(self):
        with patch("sheet_music_recognition.audio.find_ffmpeg", return_value="encoder"):
            self.reject(["score.pdf", "-o", "encoder", "--mp3", "out.mp3"], "FFmpeg executable")

    def test_encoder_requires_audio_output(self):
        self.reject(['score.pdf', '-o', 'out.json', '--ffmpeg', 'ffmpeg'], 'requires --mp3')

    def test_encoder_checked_before_inference(self):
        with patch('sheet_music_recognition.audio.find_ffmpeg', side_effect=RuntimeError('Encoder unavailable')):
            self.reject(['score.pdf', '-o', 'out.json', '--mp3', 'out.mp3'], 'Encoder unavailable')
