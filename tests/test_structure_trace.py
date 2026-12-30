# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import json
import tempfile
import unittest
from pathlib import Path

import numpy as np

from sheet_music_recognition import reader
from sheet_music_recognition._structure_trace import StructureTrace
from sheet_music_recognition.whitening import WhiteningResult


class StructureTraceTest(unittest.TestCase):
    def test_diagnostic_is_opt_in_and_does_not_change_a_guide(self):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine.model_sha256 = "test"
        gray = np.full((128, 240), 255, np.uint8)
        prepared = reader._PreparedPage(gray, gray, {}, WhiteningResult(gray, False, "a", "a"))
        markers = []

        def decode(args, pixels):
            output = Path(args[1])
            marker = output.with_suffix(".structure.jsonl")
            markers.append(marker.exists())
            if marker.exists():
                marker.write_text('bad\n' + json.dumps(dict(
                    route="raw", disposition="selected", reason="fallback", path="private",
                    primary=dict(supported=3, label="private"))) + '\n', encoding="utf-8")
            output.write_text(json.dumps(dict(score={}, events=[{}])), encoding="utf-8")

        def run():
            return engine._decode_page(prepared, (4, 4), 0, 2, None, run_decoder=decode)
        original = run()
        events = []
        engine.structure_observer = events.append
        self.assertEqual(run(), original)
        self.assertEqual(markers, [False, True])
        self.assertEqual(events[0], dict(route="raw", disposition="selected", reason="fallback",
                                         page=2, attempt=1, primary=dict(supported=3)))
        self.assertEqual(events[-1]["route"], "page")
        engine.structure_observer = lambda event: 1 / 0
        self.assertEqual(run(), original)

    def test_failed_retry_and_copied_page_preserve_selected_score(self):
        records = []
        with tempfile.TemporaryDirectory() as folder:
            trace = StructureTrace(records.append, Path(folder) / "score.json", 0)
            def decode(args):
                self.assertEqual(trace.marker.read_bytes(), b"")
                if args == "fail":
                    raise RuntimeError("private")
                return dict(score={})
            wrapped = trace.wrap(decode)
            selected = wrapped("original")
            wrapped("retry")
            with self.assertRaises(RuntimeError):
                wrapped("fail")
            trace.finish(dict(selected))
            self.assertFalse(trace.marker.exists())
        self.assertEqual([(row["attempt"], row["disposition"]) for row in records],
                         [(3, "failed"), (1, "selected"), (2, "superseded")])
        self.assertNotIn("private", str(records))

    def test_never_replaces_an_existing_marker(self):
        with tempfile.TemporaryDirectory() as folder:
            trace = StructureTrace(lambda _: None, Path(folder) / "score.json", None)
            trace.marker.write_bytes(b"keep")
            trace.wrap(lambda options: {})({})
            self.assertEqual(trace.marker.read_bytes(), b"keep")

    def test_host_reports_its_choice_after_export(self):
        from unittest.mock import patch
        from sheet_music_recognition.v11print import reader11

        engine = reader11.Reader11.__new__(reader11.Reader11)
        events = []
        engine.structure_observer = events.append
        chosen = {"pages": [{}]}

        def export(document, output):
            self.assertIs(document, chosen)
            self.assertEqual(events, [])
            output.write_bytes(b"tested")

        with tempfile.TemporaryDirectory() as folder, patch.object(reader11.Reader10, "read", return_value={}), \
                patch.object(reader11, "accept", return_value=("meter", chosen)), \
                patch.object(reader11, "emit", side_effect=export):
            target = Path(folder) / "target.xml"
            self.assertIs(engine.read("untouched.png", target), chosen)
            self.assertEqual(target.read_bytes(), b"tested")
        self.assertEqual(events, [dict(route="host", disposition="selected", reason="meter")])
