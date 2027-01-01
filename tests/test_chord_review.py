# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import unittest
from unittest.mock import Mock

import numpy as np

from sheet_music_recognition.chord_review import _sites, review


def sample():
    ink = np.full((512, 512), 255, np.uint8)
    labels = np.zeros_like(ink)
    notes, events = [], []
    for x, y, step, beat in [(128, 240, 6, 0), (128, 256, 4, 0),
                             (240, 240, 6, 1), (360, 240, 6, 2)]:
        events.append(dict(measureIndex=0, staffIndex=0, x=x, y=y, startBeat=beat,
                           durationBeats=1, sourceNoteIndex=len(notes)))
        notes.append(dict(visualSize="FULL", crossStaffBeam=False, tupletDivisor=1, staffStep=step))
    for x in (240, 360):
        ink[250:263, x-6:x+7] = 0
        ink[235:288, x-8] = 0
        labels[250:263, x-6:x+7] = 5
    page = dict(score=dict(notes=notes), events=events, width=512, height=512)
    engine = Mock(model_sha256="same")
    engine._new_review_worker.return_value = engine

    def oval(tile):
        assert tile.shape == (320, 320)
        result = np.zeros_like(tile)
        result[150:170, 148:172] = 2
        return result
    engine.predict.side_effect = oval
    return engine, page, ink.copy(), ink, labels


class ChordReviewTest(unittest.TestCase):
    def test_interleaved_attacks_keep_projected_sites_in_input_order(self):
        _, page, raw, gray, mask = sample()
        events = page["events"]
        page["events"] = [events[3], events[1], events[2], events[0]]
        sites = list(_sites(page, gray, raw, mask))
        self.assertEqual([site[2] for site in sites], [360, 240])
        events[0]["durationBeats"] = .5
        self.assertEqual(list(_sites(page, gray, raw, mask)), [])

    def test_column_must_have_ink_and_independent_support_at_both_scales(self):
        engine, page, raw, gray, mask = sample()
        original = mask.copy()
        patched, sites = review(engine, page, raw, gray, mask)
        self.assertEqual([site[:5] for site in sites], [(0, 0, 240, 256, 4), (0, 0, 360, 256, 4)])
        np.testing.assert_array_equal(mask, original)
        self.assertEqual(patched[256, 240], 2)
        self.assertEqual(engine.predict.call_count, 4)

    def test_absent_optical_or_rhythmic_support_skips_model(self):
        for change in ("shaft", "source", "roster", "beat", "mask", "frame"):
            with self.subTest(change=change):
                engine, page, raw, gray, mask = sample()
                if change == "shaft":
                    gray[:, 232] = 255
                elif change == "source":
                    raw[:] = 255
                elif change == "roster":
                    page["events"][1]["staffIndex"] = 1
                elif change == "beat":
                    page["events"][1]["startBeat"] = .5
                elif change == "mask":
                    mask[:] = 0
                else:
                    page["width"] += 1
                self.assertIsNone(review(engine, page, raw, gray, mask))
                engine._new_review_worker.assert_not_called()

    def test_rejects_connected_flags_and_single_scale_predictions(self):
        for fail in ("flag", "blank"):
            with self.subTest(fail=fail):
                engine, page, raw, gray, mask = sample()
                oval = engine.predict.side_effect
                def alternate(tile):
                    result = oval(tile)
                    if fail == "flag":
                        result[:, 160] = 2
                    elif engine.predict.call_count % 2 == 0:
                        result.fill(0)
                    return result
                engine.predict.side_effect = alternate
                self.assertIsNone(review(engine, page, raw, gray, mask))
