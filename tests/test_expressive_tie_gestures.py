# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""An equivalent tempo mark must not erase a later distinct gesture."""
import copy
import unittest
from sheet_music_recognition.midi import performance_events
from test_expressive_performance import document, expression


def pitches(first, second, expressive):
    mark = expression('TEMPO_MARKING')
    mark['qualifierText'] = 'adagio'
    mark['evidence'][0]['printedText'] = 'Adagio'
    score = document([mark] if expressive else [])
    head, tail = score['pages'][0]['events']
    head.update(first)
    tail.update(second, midi=head['midi'], tiedFromPrevious=True)
    before = copy.deepcopy(score)
    _, messages, _ = performance_events(score, 66)
    if score != before:
        raise AssertionError('Changed a written tie or gesture')
    return [raw[1] for _, _, raw in messages if raw[0] & 0xf0 == 0x90]


class ExpressiveTieGestureTests(unittest.TestCase):
    def check_clocks(self, first, second, expected):
        for expressive in (False, True):
            with self.subTest(expressive=expressive, first=first, second=second):
                self.assertEqual(expected, pitches(first, second, expressive))

    def test_distinct_tremolo_on_tied_head(self):
        slow, fast = dict(tremoloBeats=.5), dict(tremoloBeats=.25)
        self.check_clocks({}, slow, [69] * 5)
        self.check_clocks(slow, fast, [69] * 12)

    def test_unmarked_tail_keeps_owned_tremolo(self):
        self.check_clocks(dict(tremoloBeats=.5), {}, [69] * 8)

    def test_glissando_belongs_to_its_own_span(self):
        gesture = dict(glissando=dict(style='white_keys', targetMidi=77))
        run = [69, 71, 72, 74, 76]
        self.check_clocks({}, gesture, [69] + run)
        self.check_clocks(gesture, {}, run + [69])

    def test_bad_tied_subdivision_cannot_hide_inside_valid_duration(self):
        for expressive in (False, True):
            with self.assertRaisesRegex(ValueError, 'tremolo'):
                pitches({}, dict(tremoloBeats=.3), expressive)
