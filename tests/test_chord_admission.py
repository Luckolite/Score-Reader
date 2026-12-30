# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Synthetic, single-page controls for additive chord repair."""
import unittest
from copy import deepcopy

import numpy as np

from sheet_music_recognition._chord_admission import accepts


def _page(added=False):
    lane = dict(measureIndex=0, staffIndex=0, staffCount=2, tiedFromPrevious=False)
    positions = [(100, 4), (200, 6), (300, 3)]
    if added:
        positions.insert(2, (200, 4))
    notes, events = [], []
    for i, (x, step) in enumerate(positions):
        y = 128 - step * 8
        notes.append(dict(lane, staffStep=step, pageY=y / 400, positionInMeasure=x / 400,
                          visualSize="FULL", tupletDivisor=1, writtenAccidental=2,
                          crossStaffBeam=False, stemDirection=1, beamCount=0))
        events.append(dict(lane, x=x, y=y, startBeat=x / 100 - 1, durationBeats=1,
                           midi={3: 65, 4: 67, 6: 71}[step], durationFallback=False,
                           sourceNoteIndex=i))
    last = len(notes) - 1
    beam = dict(groups=[], noteOrigins=[dict(pageIndex=0, noteIndex=i) for i in range(len(notes))])
    score = dict(notes=notes, measures=[dict(left=0, right=1)], rests=[], beamSource=beam)
    return dict(width=400, height=400, score=score, events=events, totalBeats=3,
                printedAccidentals=[dict(noteIndex=last, accidental=0)])


class ChordAdmissionTest(unittest.TestCase):
    sites = [[0, 0, 200, 96, 4, 16]]

    def test_only_exact_additions(self):
        original, candidate = _page(), _page(True)
        self.assertTrue(accepts(original, candidate, iter(self.sites)))
        self.assertFalse(accepts(original, original, self.sites))
        self.assertFalse(accepts(candidate, original, self.sites))
        for i, wrong in enumerate((1, 1, 208, 106, 5, 80)):
            changed = deepcopy(self.sites)
            changed[0][i] = wrong
            self.assertFalse(accepts(original, candidate, changed))

    def test_no_rewriting(self):
        for path, value in (
            (("totalBeats",), 4), (("score", "rests"), [{}]),
            (("score", "notes", 0, "staffStep"), 3),
            (("score", "notes", 2, "writtenAccidental"), 1),
            (("score", "notes", 2, "pageY"), .30),
            (("score", "notes", 2, "staffIndex"), 1),
            (("score", "beamSource", "noteOrigins", 2, "noteIndex"), 1),
            (("events", 0, "startBeat"), .25), (("events", 2, "startBeat"), 1.5),
            (("events", 2, "durationBeats"), .5), (("events", 2, "midi"), 68),
            (("events", 2, "staffIndex"), 1), (("events", 2, "x"), 220),
            (("events", 3, "sourceNoteIndex"), 2), (("printedAccidentals", 0, "noteIndex"), 2),
        ):
            with self.subTest(path=path):
                candidate = _page(True)
                obj = candidate
                for key in path[:-1]:
                    obj = obj[key]
                obj[path[-1]] = value
                self.assertFalse(accepts(_page(), candidate, self.sites))

    def test_missing_or_duplicated_playback(self):
        candidate = _page(True)
        candidate["events"].append(candidate["events"][2])
        self.assertFalse(accepts(_page(), candidate, self.sites))
        candidate["events"].pop()
        candidate["events"].pop(2)
        self.assertFalse(accepts(_page(), candidate, self.sites))

    def test_clock_provenance(self):
        original, candidate = _page(), _page(True)
        for page in (original, candidate):
            page["score"]["clockContextSource"] = dict(
                noteCount=len(page["events"]), voiceGroups=[], glyphLedgers=[], printedValues=[],
                origin=dict(labelsSha256=str(len(page["events"])), rasterSha256="same"))
        self.assertTrue(accepts(original, candidate, self.sites))
        clock = candidate["score"]["clockContextSource"]
        clock["origin"]["rasterSha256"] = "different"
        self.assertFalse(accepts(original, candidate, self.sites))
        clock["origin"]["rasterSha256"] = "same"
        clock["voiceGroups"].append(dict(noteIndices=[0, 2], restIndices=[], kind="ATTACK_CHORD",
                                         measure=0, staff=0, staffs=2, status="SOURCE_PREMISE",
                                         sourceRoute="paired-raster-continuous-shaft"))
        self.assertFalse(accepts(original, candidate, self.sites))

class ChordDispatchTest(unittest.TestCase):
    def test_alternate_packet_keeps_source_and_isolates_failed_retries(self):
        import gzip
        import json
        from pathlib import Path
        from unittest.mock import patch
        from sheet_music_recognition import reader
        from sheet_music_recognition.whitening import WhiteningResult

        for mode in ("accept", "retimed", "failure", "disabled"):
            with self.subTest(mode=mode):
                engine = reader.Interpreter.__new__(reader.Interpreter)
                engine.model_sha256 = "test"
                engine._retry_uncertain = mode != "disabled"
                gray = np.full((400, 400), 248, np.uint8)
                labels = np.zeros_like(gray)
                prepared = reader._PreparedPage(gray, labels, {}, WhiteningResult(gray, False, "a", "a"))
                packets = []
                before = _page()
                after = _page(True)
                if mode == "retimed":
                    after["events"][0]["durationBeats"] = 2

                def decode(args, pixels):
                    packets.append(gzip.decompress(Path(args[0]).read_bytes()))
                    if len(packets) == 2 and mode == "failure":
                        raise RuntimeError("No review available")
                    output = after if len(packets) == 2 else before
                    Path(args[1]).write_text(json.dumps(output), encoding="utf-8")

                updated = labels.copy()
                updated[96, 200] = 2
                with patch("sheet_music_recognition.chord_review.review",
                           return_value=(updated, ChordAdmissionTest.sites)):
                    result = engine._decode_page(prepared, (4, 4), 0, 0, None, run_decoder=decode)
                self.assertEqual(result["events"], (after if mode == "accept" else before)["events"])
                self.assertEqual(len(packets), 1 if mode == "disabled" else 2)
                if len(packets) == 2:
                    self.assertEqual(packets[0][12+gray.size:], packets[1][12+gray.size:])
                    self.assertEqual(packets[1][12:12+gray.size], updated.tobytes())
                self.assertFalse(labels.any())
