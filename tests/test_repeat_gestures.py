# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""A repeat boundary may cut a gesture but must not duplicate its attack."""
import copy
import unittest
from sheet_music_recognition.midi import performance_events
from test_navigation_midi import direction, document, note
from test_expressive_performance import expression


def play(first, *, glide=False, expressive=False):
    owner = dict(measureIndex=0, staffIndex=0, staffCount=1)
    event = dict(note(0, 60, 8), **owner)
    if glide:
        event['glissando'] = dict(style='white_keys', targetMidi=72)
    doc = document([4, 4], [event], [direction(first, 4), direction(2, 5)])
    score = doc['pages'][0]['score']
    score['notes'] = [dict(owner, articulations=0 if glide else 4)]
    if expressive:
        mark = expression('TEMPO_MARKING')
        mark['qualifierText'] = 'adagio'
        mark['evidence'][0]['printedText'] = 'Adagio'
        score['expressiveEvents'] = [mark]
    before = copy.deepcopy(doc)
    _, messages, end = performance_events(doc, 66)
    if doc != before:
        raise AssertionError('Changed source duration or mark')
    return [(round(t * (16 - 4 * first) / end, 3), raw[0] & 0xf0, raw[1])
            for t, _, raw in messages if raw[0] & 0xf0 in (0x80, 0x90)]


class RepeatGestureTest(unittest.TestCase):
    def test_glissando_follows_each_contiguous_visit_once(self):
        for start in (0, 1):
            for expressive in (False, True):
                with self.subTest(start=start, expressive=expressive):
                    attacks = [(t, p) for t, kind, p in play(start, glide=True, expressive=expressive)
                               if kind == 0x90]
                    self.assertEqual([60, 62, 64, 65, 67, 69, 71] * 2, [p for _, p in attacks])
                    self.assertEqual([0, 8], [t for t, p in attacks if p == 60])

    def test_return_into_tail_does_not_repeat_opening_staccato(self):
        for expressive in (False, True):
            with self.subTest(expressive=expressive):
                releases = [t for t, kind, _ in play(1, expressive=expressive) if kind == 0x80]
                self.assertEqual([4, 12], releases)

    def test_return_to_attack_keeps_opening_staccato(self):
        self.assertEqual([4, 12], [t for t, kind, _ in play(0) if kind == 0x80])
