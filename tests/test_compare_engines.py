# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Exercise the CLI against synthetic scores, including failed exports."""
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

CORPUS = Path(__file__).resolve().parents[1] / "benchmarks/corpus"
NOTE = "<note><pitch><step>C</step><octave>4</octave></pitch><duration>1</duration></note>"
REST = "<note><rest/><duration>1</duration></note>"


def score(*bars):
    measures = "".join(f"<measure>{bar}</measure>" for bar in bars)
    return f"<score-partwise><part>{measures}</part></score-partwise>"


class EngineComparisonTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        cases = []
        for name, xml in (("a", score(NOTE + NOTE, REST)), ("b", score(NOTE))):
            (self.root / f"{name}.musicxml").write_text(xml)
            entry = dict(file=f"{name}.musicxml", sha256=hashlib.sha256(xml.encode()).hexdigest())
            cases.append(dict(id=name, work=name, cohort="test", condition="test",
                              image=entry, reference=entry))
        (self.root / "manifest.json").write_text(json.dumps(dict(schema=1, cases=cases)))
        (self.root / "other").mkdir()
        (self.root / "other/a.musicxml").write_text(score(NOTE.replace(
            "</note>", "<staff>2</staff></note>") + NOTE, REST, REST))
        self.command = [sys.executable, str(CORPUS / "compare_engines.py"), "manifest.json", "out.json"]
        for engine, predictions in (("reference", "."), ("second", "other")):
            subprocess.run([sys.executable, str(CORPUS / "run.py"), "manifest.json", engine,
                            "--predictions", predictions], cwd=self.root, check=True, capture_output=True)
            results = self.root / engine / "results.json"
            data = json.loads(results.read_bytes())
            marks = dict(versions={"musicdiff": "test"}, manifestSha256=data["run"]["manifestSha256"],
                         noteResultsSha256=hashlib.sha256(results.read_bytes()).hexdigest(),
                         cases=[dict(id=r["id"], status=r["status"], omrNed=int(r["status"] != "ok"))
                                for r in data["cases"]])
            (self.root / engine / "marks.json").write_text(json.dumps(marks))
            self.command.extend(["--engine", engine, str(results), predictions, engine + "/marks.json"])

    def test_rest_only_missing_extra_and_staff(self):
        subprocess.run(self.command, cwd=self.root, check=True, capture_output=True)
        report = json.loads((self.root / "out.json").read_bytes())
        self.assertEqual(report["commonIds"], ["a"])
        both = report["engines"]
        self.assertEqual(both["reference"]["allInputs"]["perfectMeasures"], 3)
        second = both["second"]
        self.assertEqual(second["allInputs"]["perfectMeasures"], 1)
        self.assertEqual(second["allInputs"]["measures"], 4)
        self.assertEqual(second["allInputs"]["meanOmrNed"], .5)
        self.assertEqual(second["commonExports"]["exactF1"], .5)
        self.assertEqual(second["commonExports"]["ignoringStaffF1"], 1)

    def test_reject_changed_files_and_unrelated_receipts(self):
        wrong = self.command[:-1] + ["reference/marks.json"]
        result = subprocess.run(wrong, cwd=self.root, capture_output=True)
        self.assertIn(b"Unrelated notation receipt", result.stderr)
        (self.root / "other/a.musicxml").write_text(score(NOTE))
        result = subprocess.run(self.command, cwd=self.root, capture_output=True)
        self.assertIn(b"Changed export", result.stderr)
