# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import contextlib
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import Mock, patch

import numpy as np

from sheet_music_recognition import cli, reader
from sheet_music_recognition.whitening import WhiteningResult


class UncertaintyReportsTest(unittest.TestCase):
    def decode(self, first, alternate=None):
        engine = reader.Interpreter.__new__(reader.Interpreter)
        engine.model_sha256 = "fixture"
        engine._retry_uncertain = True
        engine._model_path, engine._threads = None, 2
        gray = np.full((20, 128), 255, np.uint8)
        review = np.full((40, 2048), 255, np.uint8)
        prepared = reader._PreparedPage(gray, gray, {}, WhiteningResult(gray, False, "raw", "raw"),
                                       review_gray=review)
        worker = Mock(model_sha256="fixture")
        worker.predict.return_value = np.zeros_like(review)
        worker.paper_whitening.correct.return_value = WhiteningResult(review, False, "review", "review")
        attempts = []

        def decode(args, _pixels):
            second = "--review-raster" in args
            attempts.append(second)
            data = {"events": [{"midi": 64, "x": 20, "y": 10}],
                    "score": {"meterChanges": []}, "measureBeats": [4, 4, 4]}
            if second and isinstance(alternate, Exception):
                raise alternate
            data.update(alternate if second else first)
            Path(args[1]).write_text(json.dumps(data), encoding="utf8")

        with patch.object(reader, "Interpreter", return_value=worker):
            page = engine._decode_page(prepared, reader._DEFAULT_METER, 0, 3, None, run_decoder=decode)
        return page, attempts

    def test_first_pass_note_advisory_does_not_claim_a_second_scan(self):
        page, attempts = self.decode({"headReviewMeasures": [0, 2]})
        self.assertEqual(attempts, [False])
        self.assertEqual(page["headReviewMeasures"], [0, 2])
        issue = next(w for w in page["warnings"] if "noteheads" in w)
        self.assertIn("1, 3", issue)
        self.assertNotIn("Two scans", issue)
        self.assertNotIn("first reading was kept", issue)
        self.assertEqual(page["events"][0]["midi"], 64)

    def test_rejected_alt_scan_cannot_hide_first_scan_flags(self):
        first = {"headReviewMeasures": [2], "reviewRequest": True, "deepReviewRequested": True}
        page, attempts = self.decode(first, {"headReviewMeasures": [0, 2], "reviewAccepted": False})
        self.assertEqual(attempts, [False, True])
        self.assertEqual(page["headReviewMeasures"], [0, 2])
        narrower, _ = self.decode(first, {"headReviewMeasures": [0], "reviewAccepted": False})
        self.assertEqual(narrower["headReviewMeasures"], [0, 2])
        self.assertEqual(narrower["events"][0]["midi"], 64)

    def test_accepted_partial_keeps_only_selected_scan_advice(self):
        first = {"headReviewMeasures": [2], "reviewRequest": True, "deepReviewRequested": True}
        page, attempts = self.decode(first, {"headReviewMeasures": [1], "partialReviewAccepted": True})
        self.assertEqual(attempts, [False, True])
        self.assertTrue(page["recognitionReview"]["partial"])
        self.assertEqual(page["headReviewMeasures"], [1])
        issue = next(w for w in page["warnings"] if "noteheads" in w)
        self.assertNotIn("first reading was kept", issue)

    def test_late_deep_failure_does_not_incorrectly_warn_about_opening_meter(self):
        first = {"timingReviewMeasures": [2], "reviewRequest": True, "deepReviewRequested": True}
        page, attempts = self.decode(first, RuntimeError("candidate unavailable"))
        self.assertEqual(attempts, [False, True])
        self.assertTrue(page["recognitionReview"]["unavailable"])
        self.assertTrue(any("Additional recognition" in w for w in page["warnings"]))
        self.assertFalse(any("Check the opening meter" in w for w in page["warnings"]))
        self.assertEqual(page["events"][0]["midi"], 64)

    def test_cli_reports_specific_issues_against_physical_source_pages(self):
        page, _ = self.decode({"headReviewMeasures": [1], "timingReviewMeasures": [2]})
        page["sourcePage"] = 9
        blank, _ = self.decode({"events": []})
        blank["sourcePage"] = 16
        doc = {"pages": [page, blank]}
        with tempfile.TemporaryDirectory() as temp:
            output = Path(temp) / "score.json"
            errors = io.StringIO()
            with patch("sys.argv", ["score-reader", "fixture.pdf", "-o", str(output), "--pages", "9,16"]),                     patch.object(cli, "Interpreter"), patch.object(cli, "interpret_document", return_value=doc),                     contextlib.redirect_stderr(errors):
                cli.main()
            self.assertEqual(json.loads(output.read_text(encoding="utf8")), doc)
            notices = errors.getvalue()
            self.assertIn("Page 9: Check noteheads", notices)
            self.assertIn("Page 9: Check rhythm", notices)
            self.assertIn("Page 16: No playable notes detected", notices)
            self.assertNotIn("Experimental recognition", notices)
            self.assertNotIn("OCR can miss", notices)


if __name__ == "__main__":
    unittest.main()
