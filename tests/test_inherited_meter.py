# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
from copy import deepcopy
from pathlib import Path
import tempfile
import unittest
from zipfile import ZipFile

from sheet_music_recognition.inherited_meter import (
    AdjacentMeterContext, decoder_reports_adjacent_meter, retain_rhythm_only,
)


class InheritedMeterTest(unittest.TestCase):
    def setUp(self):
        self.original = {
            "measureBeats": [4],
            "score": {"notes": [{"staffStep": 2, "beamCount": 1}], "meterChanges": []},
            "events": [{"sourceNoteIndex": 0, "midi": 69, "startBeat": 1, "durationBeats": .5}],
            "timingReviewMeasures": [0],
            "printedGrandStaff": [[0, 1]],
        }
        self.reread = deepcopy(self.original)
        self.reread["score"]["notes"][0]["beamCount"] = 2
        self.reread["events"][0]["durationBeats"] = .25
        self.reread.pop("timingReviewMeasures")

    def test_accepts_a_source_bound_rhythm_only_update(self):
        self.assertEqual(retain_rhythm_only(self.original, self.reread), self.reread)
        self.assertEqual(self.original["events"][0]["durationBeats"], .5)

    def test_rejects_different_event_pitches_and_staff_owners(self):
        for edits in ({"midi": 70}, {"staffIndex": 1}, {"x": 12}, {"sourceNoteIndex": 1}):
            with self.subTest(edits=edits):
                candidate = deepcopy(self.reread)
                candidate["events"][0].update(edits)
                self.assertIs(retain_rhythm_only(self.original, candidate), self.original)

    def test_rejects_changed_event_count(self):
        self.reread["events"].clear()
        self.assertIs(retain_rhythm_only(self.original, self.reread), self.original)

    def test_rejects_changed_score_owners_and_warnings(self):
        for key, value in (("printedGrandStaff", [[1, 0]]), ("measureBeats", [3]),
                           ("timingReviewMeasures", [0, 1])):
            with self.subTest(key=key):
                reread = {**self.reread, key: value}
                self.assertIs(retain_rhythm_only(self.original, reread), self.original)

    def test_rejects_changed_notation_pitch_even_when_events_match(self):
        self.reread["score"]["notes"][0]["staffStep"] = 3
        self.assertIs(retain_rhythm_only(self.original, self.reread), self.original)

    def test_binds_evidence_to_the_immediate_selected_successor(self):
        earlier = {"measures": [{}, {}], "firstMeasureNumber": 1}
        later = {"measures": [{}], "firstMeasureNumber": 3}
        evidence = {"width": 1200, "height": 900, "original": "b" * 64,
                    "labels": "c" * 64, "corrected": "d" * 64, "unmarked": True}
        with tempfile.TemporaryDirectory() as temp:
            context = AdjacentMeterContext("a" * 64, 3, [0, 1])
            self.assertEqual(context.take_proof(0, {"meter": [4, 4]}, (4, 4), temp, earlier), ())
            options = context.take_proof(1, evidence, (4, 4), temp, later)
            self.assertEqual(options[0], "--verified-meter")
            self.assertEqual(options[2:], ("--source-document", "a" * 64))
            fields = Path(options[1]).read_text(encoding="ascii").split()
            self.assertEqual(fields[:8], ["meter-evidence-1", "0", "1", "3", "1200", "900", "4", "4"])
            self.assertEqual(fields[8:], [key * 64 for key in "abcd"])
            self.assertEqual(context.take_proof(2, evidence, (4, 4), temp, later), ())

    def test_vetoes_meter_disagreement_a_gap_or_conflicting_numbering(self):
        before = {"measures": [{}, {}], "firstMeasureNumber": 5}
        after = {"measures": [{}], "firstMeasureNumber": 7}
        cases = ((1, (3, 4), True, 7), (2, (4, 4), True, 7), (1, (4, 4), False, 7),
                 (1, (4, 4), True, 1), (1, (4, 4), True, 8))
        with tempfile.TemporaryDirectory() as temp:
            for next_page, meter, unmarked, number in cases:
                with self.subTest(page=next_page, meter=meter, unmarked=unmarked, number=number):
                    ctx = AdjacentMeterContext("a" * 64, 3, [0, next_page])
                    ctx.take_proof(0, {"meter": [4, 4]}, (4, 4), temp, before)
                    self.assertEqual(ctx.take_proof(next_page, {"unmarked": unmarked}, meter, temp,
                                                    {**after, "firstMeasureNumber": number}), ())


    def test_retains_independent_head_warnings_when_the_retry_cannot_observe_them(self):
        self.original["headReviewMeasures"] = [0]
        result = retain_rhythm_only(self.original, self.reread)
        self.assertEqual(result["headReviewMeasures"], [0])
        self.assertEqual(result["events"], self.reread["events"])

    def test_rejects_a_new_head_warning(self):
        self.reread["headReviewMeasures"] = [0]
        self.assertIs(retain_rhythm_only(self.original, self.reread), self.original)

    def test_older_or_missing_decoder_has_no_meter_capability(self):
        with tempfile.TemporaryDirectory() as temp:
            jar = Path(temp) / "interpreter.jar"
            self.assertFalse(decoder_reports_adjacent_meter(jar))
            with ZipFile(jar, "w") as archive:
                archive.writestr("io/github/luckolite/interpreter/Main.class", b"main")
            self.assertFalse(decoder_reports_adjacent_meter(jar))
            with ZipFile(jar, "a") as archive:
                archive.writestr("io/github/luckolite/interpreter/AdjacentMeterObservation.class", b"observer")
            self.assertTrue(decoder_reports_adjacent_meter(jar))


if __name__ == "__main__":
    unittest.main()
