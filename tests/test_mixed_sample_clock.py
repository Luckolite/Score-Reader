# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Audio timing should be independent of message density and attack type."""
import unittest
from fractions import Fraction
from sheet_music_recognition.audio import (_sample_events, UnpitchedAudioPreview,
    UnpitchedNoiseAttack, SAMPLE_RATE)
from test_unpitched_consumers import pitched, unpitched, score


class MixedSampleClockTest(unittest.TestCase):
    def check_clock(self, tempos, clock):
        notes = [make(tick / 480, 40 / 480) for tick in range(0, 4 * 480, 40)
                 for make in (pitched, unpitched)]
        messages, end = _sample_events(score(notes, tempos=tempos), 120,
                                       unpitched_preview=UnpitchedAudioPreview())
        starts = [s for s, m in messages if isinstance(m, bytes) and m[0] & 0xf0 == 0x90]
        noise = [s for s, m in messages if isinstance(m, UnpitchedNoiseAttack)]
        expected = [round(clock(t) * SAMPLE_RATE) for t in range(0, 4 * 480, 40)]
        self.assertEqual(expected, noise)
        self.assertEqual(expected, starts)
        self.assertEqual(round(clock(4 * 480) * SAMPLE_RATE), end)

    def test_simultaneous_attacks_round_once(self):
        self.check_clock([], lambda t: Fraction(t, 960))

    def test_last_tempo_at_a_shared_tick_owns_following_attacks(self):
        marks = [dict(measureIndex=0, positionInMeasure=.25, bpm=bpm) for bpm in (90, 60)]
        self.check_clock(marks, lambda t: Fraction(t + max(0, t - 480), 960))
