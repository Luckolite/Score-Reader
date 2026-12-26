# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Performance attack envelopes follow real seconds and stay with their owner."""
import unittest
from sheet_music_recognition.midi import performance_events, UnpitchedMidiPreview
from test_unpitched_consumers import pitched, unpitched, score


def controls(notes, tempos=(), bpm=120):
    marks = [dict(measureIndex=0, positionInMeasure=p, bpm=value) for p, value in tempos]
    _, events, end = performance_events(score(notes, tempos=marks), bpm,
                                        unpitched_preview=UnpitchedMidiPreview(37, 50, 1))
    return [(t, m[2]) for t, _, m in events if m[0] & 0xf0 == 0xb0 and m[1] == 11], end


def attack(note, initial=1., settled=.5, seconds=.3):
    return dict(note, performanceAttack=dict(gain=initial, settledGain=settled, seconds=seconds))


class AttackClockTest(unittest.TestCase):
    def test_printed_tempo_equals_equivalent_starting_clock(self):
        for make in (pitched, unpitched):
            with self.subTest(kind=make.__name__):
                notes = [attack(make())]
                self.assertEqual(controls(notes, bpm=60), controls(notes, [(0, 60)]))

    def test_change_mid_attack_preserves_real_seconds(self):
        for make in (pitched, unpitched):
            with self.subTest(kind=make.__name__):
                shape, _ = controls([attack(make())], [(.0625, 60)])
                self.assertEqual([0, 48, 96, 132, 156, 180, 204], [t for t, _ in shape])

    def test_rising_shapes_can_start_at_zero(self):
        for initial in (0., .5):
            shape, _ = controls([attack(pitched(), initial, 1.)])
            self.assertEqual((0, round(127 * initial)), shape[0])
            self.assertEqual((288, 127), shape[-1])

    def test_muted_shape_keeps_silent_time(self):
        _, messages, end = performance_events(score([attack(pitched(), 0., 0.)]))
        self.assertFalse(any(m[0] & 0xf0 == 0x90 for _, _, m in messages))
        self.assertEqual(1920, end)

    def test_channel_reuse_clears_volume(self):
        shape, _ = controls([attack(pitched()), pitched(1)])
        self.assertEqual((480, 127), shape[-1])

    def test_instant_attack_starts_settled(self):
        shape, _ = controls([attack(pitched(), seconds=0)])
        self.assertEqual([(0, 64)], shape)
