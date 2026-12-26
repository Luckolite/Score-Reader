# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
import math
import unittest
from sheet_music_recognition.midi import performance_events
from test_navigation_midi import direction, document, note


def bends(kind, *, vibrato=False, tempos=(), repeat=False, start=0, bpm=120):
    effect = dict(type=kind, semitones=0 if kind == 'none' else 2, vibrato=vibrato)
    marks = [dict(measureIndex=0, positionInMeasure=p, bpm=value) for p, value in tempos]
    doc = document([2 + start], [dict(note(start, 60, 2), guitarEffect=effect)],
                   [direction(0, 4), direction(1, 5)] if repeat else [], marks)
    before = copy.deepcopy(doc)
    _, events, _ = performance_events(doc, bpm)
    if doc != before:
        raise AssertionError('Unexpected change to written pitch or clock')
    return [(tick, raw[1] + 128 * raw[2]) for tick, _, raw in events if raw[0] & 240 == 224]


class TabTempoClockTest(unittest.TestCase):
    def test_explicit_tempo_overrides_fallback_for_every_vibrato_sample(self):
        direct = bends('none', vibrato=True, bpm=60)
        marked = bends('none', vibrato=True, tempos=[(0, 60)])
        self.assertEqual(direct, marked)
        self.assertNotEqual(direct, bends('none', vibrato=True))
        for tick, value in marked[:-1]:
            age = tick / 480
            offset = .18 * math.sin(age * math.pi * 10) * min(1, age * 4)
            self.assertEqual(round(8192 + offset * 8192 / 24), value)

    def test_release_peak_is_at_half_the_elapsed_seconds_not_half_the_beats(self):
        for kind in ('bend_release', 'whammy_release'):
            with self.subTest(kind=kind):
                samples = bends(kind, tempos=[(.5, 60)])
                # One beat at 120 followed by one at 60 gives a .75 s midpoint.
                peak = max(samples, key=lambda row: row[1])
                self.assertEqual((600, round(8192 + 2 * 8192 / 24)), peak)
                self.assertEqual((960, 8192), samples[-1])

    def test_nonzero_start_and_repeat_restart_the_vibrato_phase(self):
        first = bends('none', vibrato=True, start=1, tempos=[(0, 60)])
        self.assertEqual([(t - 480, v) for t, v in first], bends('none', vibrato=True, bpm=60))
        duplicated = bends('none', vibrato=True, start=1, tempos=[(0, 60)], repeat=True)
        self.assertEqual(first + [(t + 1440, v) for t, v in first], duplicated)

    def test_ordinary_note_without_bend_does_not_create_pitch_events(self):
        self.assertEqual([], bends('none', tempos=[(.5, 60)]))
