# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Navigation preserves sounding identities independently of pitch collisions."""
import copy
import unittest
from sheet_music_recognition.midi import performance_events
from sheet_music_recognition.navigation import project_navigation
from test_navigation_midi import direction, document, note


def timeline(events):
    return sorted((tick, message[0] & 0xf0, message[1]) for tick, _, message in events
                  if message[0] & 0xf0 in (0x80, 0x90))


class SustainedVisitTest(unittest.TestCase):
    def check_repeat(self, notes, beats=(4, 4)):
        source = document(list(beats), notes, [])
        _, once, length = performance_events(source)
        source['pages'][0]['score']['playbackDirections'] = [direction(0, 4), direction(len(beats), 5)]
        original = copy.deepcopy(source)
        _, twice, end = performance_events(source)
        self.assertEqual(original, source)
        self.assertEqual(length * 2, end)
        one = timeline(once)
        self.assertEqual(sorted(one + [(t + length, k, p) for t, k, p in one]), timeline(twice))

    def test_independent_unisons_keep_distinct_releases_across_barline(self):
        for fields in ({}, dict(staffCount=2), dict(staffCount=2, staffIndex=1), dict(tremoloBeats=.5)):
            with self.subTest(fields=fields):
                self.check_repeat([note(0, 60, 6), dict(note(1, 60, 6), **fields)])

    def test_earlier_release_cannot_claim_a_fragment(self):
        for duration in (4, 3.95):
            self.check_repeat([note(0, 60, duration), note(1, 60, 5)])

    def test_sustains_span_many_bars_but_real_attacks_remain_independent(self):
        self.check_repeat([note(0, 60, 10), note(2, 60, 9), note(4, 60), note(8, 60)], (4, 4, 4))

    def test_projections_still_expose_each_visited_bar(self):
        score = document([4, 4], [note(0, 60, 8)], [direction(0, 4), direction(2, 5)])
        result = project_navigation(score)
        self.assertEqual([0, 4, 8, 12], [row['startBeat'] for row in result['pages'][0]['events']])
