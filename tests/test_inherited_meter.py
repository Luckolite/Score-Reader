# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
from copy import deepcopy
from pathlib import Path
import tempfile
import unittest
from zipfile import ZipFile

from sheet_music_recognition.inherited_meter import (
    AdjacentMeterContext, decoder_reports_adjacent_meter, read_adjacent_pair, retain_rhythm_only,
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
            jar = Path(temp) / "score-reader-core.jar"
            self.assertFalse(decoder_reports_adjacent_meter(jar))
            with ZipFile(jar, "w") as archive:
                archive.writestr("io/github/luckolite/interpreter/Main.class", b"main")
            self.assertFalse(decoder_reports_adjacent_meter(jar))
            with ZipFile(jar, "a") as archive:
                archive.writestr("io/github/luckolite/interpreter/AdjacentMeterObservation.class", b"observer")
            self.assertTrue(decoder_reports_adjacent_meter(jar))


class PrintedPairTests(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.folder = directory.name
        self.reads = []
        self.proofs = []
        self.decoder = object()

    def read(self, page, attempts, *, fault=None):
        self.reads.append(page)
        attempt = attempts.begin_attempt()
        self.assertIs(attempt.isolated_decoder, self.decoder)
        self.assertTrue(attempt.observe_page(page))
        origin = dict(width=1600, height=1200, annotationRasterSha256="a"*64,
                      labelsSha256="b"*64, rasterSha256=("c" if page == 2 else "d")*64)
        score = dict(firstMeasureNumber=page + 1, measures=[{}], notes=[dict(beamCount=1)],
                     clockContextSource=dict(origin=origin))
        evidence = dict(width=1600, height=1200, original="a"*64, labels="b"*64,
                        corrected=origin["rasterSha256"])
        if page == 2:
            score["meterChanges"] = [dict(measureIndex=0, numerator=4, denominator=4)]
            evidence["meter"] = [4, 4]
        else:
            evidence["unmarked"] = True
        if fault == "foreign":
            origin.update(documentSha256="e"*64)
        if fault == "stale":
            evidence["corrected"] = "f"*64
        if fault == "pickup":
            score["openingPickup"] = True
        if fault == "unproved":
            evidence.clear()
        if fault == "contradiction":
            evidence["meter"] = [3, 4]
        proof = attempt.take_proof(page, evidence, (4, 4), self.folder, score)
        if proof:
            self.proofs.append(page)
            fields = Path(proof[1]).read_text().split()
            self.assertEqual(fields[:4], ["meter-evidence-1", "2", "3", "5"])
            if fault != "unchanged":
                score = dict(score, notes=[dict(beamCount=2)])
            if fault == "pitch":
                score["notes"][0]["staffStep"] = 6
        attempts.record({"score": score}, attempt)
        if fault == "duplicate":
            attempts.record({"score": score}, attempts.begin_attempt())
        if fault == "substitution":
            score = dict(score, notes=[dict(beamCount=3)])
        return score, "grace" if fault == "alternate" else "retained"

    def pair(self, fault=None, on_page=None):
        self.reads.clear()
        self.proofs.clear()

        def read(page, attempts):
            return self.read(page, attempts, fault=fault if on_page == page else None)

        def verify(page, score):
            return on_page != page or fault != "different guide"

        return read_adjacent_pair("a"*64, 5, 2, 3, read, verify=verify, isolated_decoder=self.decoder)

    def test_unique_selected_pages_apply_an_actual_rhythm_change(self):
        self.assertEqual(self.pair()["notes"], [dict(beamCount=2)])
        self.assertEqual(self.reads, [2, 3])
        self.assertEqual(self.proofs, [3])

    def test_invalid_attempts_never_publish_an_overlay(self):
        for page in (2, 3):
            for fault in ("foreign", "stale", "pickup", "unproved", "different guide",
                          "contradiction", "alternate", "duplicate", "substitution"):
                with self.subTest(page=page, fault=fault):
                    self.assertIsNone(self.pair(fault, page))
                    self.assertEqual(self.reads, [2] if page == 2 else [2, 3])
                    if page == 2 or fault not in ("alternate", "duplicate", "substitution"):
                        self.assertFalse(self.proofs)
        self.assertIsNone(self.pair("unchanged", 3))
        self.assertIsNone(self.pair("pitch", 3))

    def test_invalid_envelopes_are_rejected_before_rendering(self):
        for args in ((None, 5, 2, 3), ("a"*64, True, 0, 1), ("a"*64, 5, 2, 4),
                     ("a"*64, 5, -1, 0), ("a"*64, 5, 4, 5), ("a"*64, 5, False, 1)):
            with self.subTest(args=args), self.assertRaises(ValueError):
                read_adjacent_pair(*args, self.read, verify=None, isolated_decoder=self.decoder)
        self.assertFalse(self.reads)


if __name__ == "__main__":
    unittest.main()
