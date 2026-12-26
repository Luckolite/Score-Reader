# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
import unittest
from test_expressive_performance import expression
from sheet_music_recognition import cue_caption
from sheet_music_recognition.midi import performance_events


def example(extra=False, mixed=False):
    owner = dict(staffIndex=0, staffCount=1)
    raw = [
        dict(
            owner,
            measureIndex=m,
            visualSize="CUE" if m < 2 else "FULL",
            articulations=0,
            positionInMeasure=0.2,
            tiedFromPrevious=tied,
        )
        for m, tied in ((0, False), (1, True), (2, False))
    ]
    events = [
        dict(
            owner,
            measureIndex=m,
            sourceNoteIndex=m,
            midi=p,
            startBeat=beat,
            durationBeats=duration,
            tiedFromPrevious=tied,
        )
        for m, p, beat, duration, tied in (
            (0, 60, 0, 4, False),
            (1, 60, 4, 4, True),
            (2, 64, 9, 1, False),
        )
    ]
    if mixed:
        raw.append(dict(raw[2], positionInMeasure=0.1, tiedFromPrevious=True))
        events.append(dict(events[2], sourceNoteIndex=3, midi=60, startBeat=8, tiedFromPrevious=True))
    source = cue_caption.OPENING_RANGE
    mark = dict(
        eventId=source + ":0:2",
        kind="UNRESOLVED_DIRECTION",
        scope="UNRESOLVED",
        staffIndex=0,
        staffCount=1,
        start=dict(measureIndex=0, quarterBeatOffset=0),
        end=dict(measureIndex=2, quarterBeatOffset=0),
        strength="UNSPECIFIED",
        targetEventId=None,
        qualifierText="",
        evidence=[
            dict(owner, sourceId=source, pageIndex=0, visualX=x, printedText=text)
            for x, text in ((0.15, "Guitar"), (0.85, "Play"))
        ],
    )
    score = dict(
        notes=raw,
        tempoChanges=[],
        expressiveEvents=[mark] + ([expression("RITARDANDO", start=8, end=12)] if extra else []),
    )
    return dict(pages=[dict(events=events, measureBeats=[4.0, 4.0, 4.0], totalBeats=12.0, score=score)])


def heard(doc):
    _, messages, _ = performance_events(doc)
    return [(t, m[1]) for t, _, m in messages if m[0] & 240 == 144 and m[2]]


class OpeningCueOwnershipTest(unittest.TestCase):
    def test_mixed_tie_is_preserved_with_or_without_expressive_clock(self):
        for expressive in (True, False):
            for mixed in (True, False):
                with self.subTest(expressive=expressive, mixed=mixed):
                    doc = example(expressive, mixed)
                    before = copy.deepcopy(doc)
                    notes = heard(doc)
                    self.assertEqual([60, 64] if mixed else [64], [pitch for _, pitch in notes])
                    self.assertGreaterEqual(notes[-1][0], 4320)
                    self.assertEqual(before, doc)

    def test_partial_or_duplicate_owner_cannot_mute_a_lane(self):
        for fault in ("duplicate", "missing", "conflict"):
            with self.subTest(fault=fault):
                doc = example()
                events = doc["pages"][0]["events"]
                if fault == "duplicate":
                    events.append(dict(events[0], midi=65))
                elif fault == "missing":
                    events.pop(2)
                else:
                    events[2]["staffCount"] = 2
                self.assertIn((0, 60), heard(doc))

    def test_stale_silence_cannot_outlive_the_printed_evidence(self):
        doc = cue_caption.playback_document(example())
        doc["pages"][0]["score"]["expressiveEvents"] = []
        self.assertEqual([(0, 60), (4320, 64)], heard(doc))

    def test_reordered_events_still_bind_by_unique_owner(self):
        doc = example()
        doc["pages"][0]["events"].reverse()
        self.assertEqual([(4320, 64)], heard(doc))

    def test_unowned_extra_event_does_not_inherit_another_notes_index(self):
        doc = example()
        events = doc["pages"][0]["events"]
        extra = dict(events[0], midi=67)
        extra.pop("sourceNoteIndex")
        events.insert(0, extra)
        self.assertEqual([(0, 67), (4320, 64)], heard(doc))
