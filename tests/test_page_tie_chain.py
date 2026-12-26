# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
import tempfile
import unittest
from test_boundary_ties import document
from test_navigation_midi import direction, note_intervals
from sheet_music_recognition.midi import write_midi
from sheet_music_recognition.musicxml import write_musicxml
from sheet_music_recognition.boundary_ties import resolve_boundary_ties
import xml.etree.ElementTree as ET
from pathlib import Path


def example(tied=True, repeat=False):
    doc = document()
    a, b = doc["pages"]
    a["events"][0].update(midi=61, boundaryAccidental=1, measureIndex=0)
    b["events"][0].update(durationBeats=1, measureIndex=0)
    b["score"]["meterChanges"] = [dict(measureIndex=0, numerator=6, denominator=8)]
    b["totalBeats"] = 3
    b["measureBeats"] = [3]
    for i in (1, 2):
        e = dict(b["events"][0], sourceNoteIndex=i, tiedFromPrevious=tied and i == 1, startBeat=i)
        for k in ("boundaryAccidental", "boundaryTies", "boundaryPitch"):
            e.pop(k)
        b["events"].append(e)
    for p in (a, b):
        p["score"]["notes"] = [
            dict(
                measureIndex=0,
                staffIndex=0,
                staffCount=1,
                staffStep=-2,
                clefBottomDiatonic=30,
                tiedFromPrevious=e["tiedFromPrevious"],
                writtenAccidental=e.get("boundaryAccidental", 2),
            )
            for e in p["events"]
        ]
    if repeat:
        a["score"]["playbackDirections"] = [direction(0, 4)]
        b["score"]["playbackDirections"] = [direction(1, 5)]
    return doc


class PageTieChainTest(unittest.TestCase):
    def test_changed_meter_and_repeat_keep_the_tie_but_not_the_next_attack(self):
        for repeat in (False, True):
            with self.subTest(repeat=repeat), tempfile.TemporaryDirectory() as directory:
                doc = example(repeat=repeat)
                midi, xml = Path(directory) / "test.mid", Path(directory) / "test.musicxml"
                write_midi(doc, midi)
                write_musicxml(doc, xml)
                expected = [(61, 0, 2880), (60, 2880, 3360)]
                if repeat:
                    expected.extend([(61, 3360, 6240), (60, 6240, 6720)])
                self.assertEqual(expected, note_intervals(midi.read_bytes()))
                root = ET.parse(xml)
                self.assertEqual(["4", "6"], [e.text for e in root.findall(".//time/beats")])
                self.assertEqual(4, len(root.findall(".//tie")))
                self.assertEqual(
                    ["1", "1", "1", "0"], [n.findtext("alter", "0") for n in root.findall(".//pitch")]
                )

    def test_chain_is_immutable_and_idempotent(self):
        doc = example()
        page = doc["pages"][1]
        page["events"][2]["tiedFromPrevious"] = page["score"]["notes"][2]["tiedFromPrevious"] = True
        snapshot = copy.deepcopy(doc)
        resolved = resolve_boundary_ties(doc)
        self.assertEqual([61] * 3, [e["midi"] for e in resolved["pages"][1]["events"]])
        self.assertEqual(
            [1] * 3, [n["writtenAccidental"] for n in resolved["pages"][1]["score"]["notes"]]
        )
        self.assertEqual(snapshot, doc)
        self.assertEqual(resolved, resolve_boundary_ties(resolved))

    def test_unproved_or_marked_continuations_are_not_retuned(self):
        for target, field, value in (
            ("notes", "writtenAccidental", 0),
            ("notes", "staffStep", -1),
            ("notes", "tiedFromPrevious", False),
            ("notes", "clefBottomDiatonic", -1),
            ("events", "sourceNoteIndex", 0),
            ("events", "tiedFromPrevious", False),
            ("events", "startBeat", 1.1),
            ("events", "durationFallback", True),
            ("events", "clefInferred", True),
            ("events", "writtenMidi", 60),
        ):
            with self.subTest(target=target, field=field):
                doc = example()
                page = doc["pages"][1]
                (page if target == "events" else page["score"])[target][1][field] = value
                self.assertEqual(60, resolve_boundary_ties(doc)["pages"][1]["events"][1]["midi"])

    def test_unison_at_old_or_new_pitch_blocks_transfer(self):
        for pitch in (60, 61):
            with self.subTest(pitch=pitch):
                doc = example()
                page = doc["pages"][1]
                page["events"].append(
                    dict(page["events"][0], boundaryTies=0, sourceNoteIndex=3, midi=pitch)
                )
                page["score"]["notes"].append(page["score"]["notes"][0].copy())
                self.assertEqual(60, resolve_boundary_ties(doc)["pages"][1]["events"][1]["midi"])
