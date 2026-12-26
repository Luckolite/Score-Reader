# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
import unittest
from sheet_music_recognition.navigation import _same_document_segno
from test_expressive_performance import expression
from test_navigation_midi import note, direction
from sheet_music_recognition.midi import performed_document


def edition(index, expressive, digest="a", mismatch=False):
    marks = [direction(10, 1), direction(15, 2), direction(15, 3)]
    if index == 0:
        marks.insert(0, direction(3, 0))
    changes = [expression("RITARDANDO", start=88, end=92)] if expressive else []
    notes = []
    events = []
    for m in range(24):
        for n in range(6):
            step = (m + 2 * n) % 12
            notes.append(
                dict(
                    measureIndex=m,
                    staffIndex=0,
                    staffCount=1,
                    positionInMeasure=n / 6,
                    clefBottomDiatonic=30,
                    staffStep=step + (4 if mismatch else 0),
                    beamCount=2,
                    augmentationDots=0,
                )
            )
            events.append(
                dict(
                    note(4 * m + n / 4, 60 + step, 0.25),
                    measureIndex=m,
                    sourceNoteIndex=len(events),
                    durationFallback=False,
                )
            )
    origin = dict(
        documentSha256=digest * 64,
        rasterSha256="c" * 64,
        width=128,
        height=96,
        physicalPageIndex=index,
        physicalPageCount=2,
    )
    score = dict(
        notes=notes,
        clockContextSource=dict(origin=origin),
        playbackDirections=marks,
        firstMeasureNumber=1,
        tempoChanges=[],
        expressiveEvents=changes,
    )
    return dict(measureBeats=[4] * 24, totalBeats=96, events=events, sourcePage=index + 1, score=score)


def sample(expr=False, **opts):
    return dict(pages=[edition(0, expr), edition(1, expr, **opts)])


class EditionNavigationTest(unittest.TestCase):
    def test_printed_slowing_cannot_disable_a_proved_return(self):
        ordinary, _, _ = performed_document(sample())
        doc = sample(True)
        before = copy.deepcopy(doc)
        projected, _, expressive = performed_document(doc)
        self.assertTrue(expressive)
        for linear, shaped in zip(ordinary["pages"], projected["pages"], strict=True):
            self.assertEqual(186, len(linear["events"]))
            self.assertEqual([n["midi"] for n in linear["events"]], [n["midi"] for n in shaped["events"]])
            self.assertGreater(shaped["totalBeats"], linear["totalBeats"])
        self.assertEqual(before, doc)

    def test_unbound_or_foreign_editions_do_not_supply_a_jump_target(self):
        for case in ("foreign", "raster", "page", "mismatch", "dimensions", "position"):
            with self.subTest(case=case):
                pages = sample(digest="b" if case == "foreign" else "a", mismatch=case == "mismatch")[
                    "pages"
                ]
                origin = pages[1]["score"]["clockContextSource"]["origin"]
                if case == "raster":
                    origin["rasterSha256"] = "bad"
                elif case == "page":
                    pages[1]["sourcePage"] = 5
                elif case == "dimensions":
                    origin["height"] = 0
                elif case == "position":
                    del pages[1]["score"]["notes"][0]["positionInMeasure"]
                self.assertTrue(pages is _same_document_segno(pages))
