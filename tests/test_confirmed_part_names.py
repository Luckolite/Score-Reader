# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
from copy import deepcopy
from hashlib import sha256
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
import xml.etree.ElementTree as ET

from sheet_music_recognition import clock_context, musicxml
from tests.test_part_pitch import page


def source(index, short=False, swap=False):
    result = page("Violin", index)
    score = result["score"]
    context = clock_context.unavailable(12, 1, 0)
    context["origin"] = score["clockContextSource"]["origin"]
    template = score["clockContextSource"]["partWords"][0]
    names = ["Violin I", "Violin II", "Cello"]
    if swap:
        names[0], names[1] = names[1], names[0]
    for staff, full in enumerate(names):
        text = full.replace("Violin", "Vln.").replace("Cello", "Vc.") if short else full
        y = .25 + .18 * staff
        context["partWords"].append(dict(
            template, ordinal=staff, text=text, textSha256=sha256(text.encode()).hexdigest(),
            canonicalPart=full.lower(), role="PART_LABEL", status="OBSERVATION",
            bounds=dict(left=.03, right=.2, top=y-.02, bottom=y+.02)))
    notes, events = [], []
    for note, event in zip(score["notes"], result["events"]):
        for staff in range(3):
            owner = dict(staffIndex=staff, staffCount=3, clefBottomDiatonic=18 if staff == 2 else 30)
            notes.append(dict(note, **owner, pageY=.25 + .18 * staff))
            events.append(dict(event, **owner, sourceNoteIndex=len(events), midi=43 if staff == 2 else 64))
    score.update(notes=notes, clockContextSource=context)
    result["events"] = events
    return result


class ConfirmedPartNamesTest(unittest.TestCase):
    def labels(self, pages):
        doc = dict(pages=pages, initialKeyFifths=0)
        original = deepcopy(doc)
        with TemporaryDirectory() as folder:
            file = Path(folder) / "score.musicxml"
            musicxml.write_musicxml(doc, file, written_pitch=True)
            xml = ET.parse(file)
        self.assertEqual(original, doc)
        self.assertEqual(12 * sum(bool(p['measureBeats']) for p in pages), len(xml.findall(".//note/pitch")))
        self.assertFalse(xml.findall(".//transpose"))
        return [label.text for label in xml.findall(".//part-name")]

    def test_opening_abbreviations_and_repeated_source_words(self):
        self.assertEqual(["Violin I", "Violin II", "Cello"],
                         self.labels([source(0, True), source(1), source(2)]))

    def test_no_reassignment_for_desk_changes_or_incomplete_evidence(self):
        unknown = ["Staff 1", "Staff 2", "Staff 3"]
        first = source(0, True)
        self.assertEqual(unknown, self.labels([first, source(1)]))
        self.assertEqual(unknown, self.labels([first, source(1), source(2, swap=True)]))
        self.assertEqual(unknown, self.labels([first, source(2), source(3)]))
        first["score"]["clockContextSource"]["partWords"].clear()
        self.assertEqual(unknown, self.labels([first, source(1), source(2)]))

    def test_outer_spacers_do_not_replace_or_separate_corroborating_systems(self):
        def blank(index):
            return dict(sourcePage=index + 1, score=dict(notes=[], measures=[], rests=[]),
                        events=[], measureBeats=[], totalBeats=0)
        pages = [blank(0), source(1, True), source(2), source(3), blank(4)]
        self.assertEqual(["Violin I", "Violin II", "Cello"], self.labels(pages))
        pages = [source(0, True), blank(1), source(2), source(3)]
        self.assertEqual(["Staff 1", "Staff 2", "Staff 3"], self.labels(pages))
