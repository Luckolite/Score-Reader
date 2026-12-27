# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Source-owned attack marks in the ordinary MIDI and PCM event paths."""
import copy
import unittest

from sheet_music_recognition import audio, midi
from test_dynamic_performance import fixture, level, ramp, messages, velocities, expression_levels
from test_expressive_performance import expression


def marked(flags, *levels, expressions=()):
    score = fixture(*levels, expressions=expressions)
    score['pages'][0]['score']['notes'][0]['articulations'] = flags
    return score


class WrittenEmphasisTest(unittest.TestCase):
    def test_emphasis_is_ordered_local_and_settles_to_the_level(self):
        for flags, peak in ((0, 80), (1, 107), (2, 120), (3, 120), (5, 107)):
            with self.subTest(flags=flags):
                score = marked(flags)
                output = messages(score)
                self.assertEqual([peak, 80], velocities(output))
                self.assertEqual([peak, 80], velocities(audio._sample_events(score, 120)[0]))
                if flags and not flags & 4:
                    levels = expression_levels(output)
                    self.assertAlmostEqual(80, peak * levels[-2][1] / 127, delta=1)
                    self.assertEqual((960, 127), levels[-1])
                releases = [tick for tick, message in output if message[0] & 240 == 128]
                self.assertEqual([480 if flags & 4 else 960, 1920], releases)

    def test_soft_and_saturated_dynamic_levels_and_sforzato_precedence(self):
        self.assertEqual([60, 40], velocities(messages(marked(2, level(-12)))))
        self.assertEqual([127, 127], velocities(messages(marked(2, level(9)))))
        self.assertEqual([127, 113], velocities(messages(marked(1, level(6)))))
        self.assertEqual(messages(marked(0, level(-12), expressions=[expression('SFORZATO', scope='NOTE')])),
                         messages(marked(2, level(-12), expressions=[expression('SFORZATO', scope='NOTE')])))

    def test_pressure_preserves_polyphony_and_the_first_pulse_is_the_only_attack(self):
        score = marked(1)
        page = score['pages'][0]
        for i in range(2, 20):
            page['events'].append(dict(page['events'][0], sourceNoteIndex=i, midi=39+i))
            page['score']['notes'].append(dict(page['score']['notes'][0]))
        self.assertEqual([107]*19 + [80], velocities(messages(score)))
        repeated = marked(1 | 1 << 16)
        repeated['pages'][0]['events'][0]['tremoloBeats'] = .5
        self.assertEqual([107, 80, 80, 80, 80], velocities(messages(repeated)))

    def test_unchanged_marks_and_unbound_or_forged_gains(self):
        for flags in (0, 8):
            self.assertEqual([80, 80], velocities(messages(marked(flags))))
        score = marked(2)
        event = score['pages'][0]['events'][0]
        event.update(sourceNoteIndex=99, _writtenEmphasis=10)
        self.assertEqual([80, 80], velocities(messages(score)))

    def test_sustained_ramp_keeps_its_destination_and_second_attack(self):
        base = marked(0, level(-12), ramp(end=1., fixedTarget=True, decibels=0))
        score = copy.deepcopy(base)
        score['pages'][0]['score']['notes'][0]['articulations'] = 1
        def sounding(events, tick):
            velocity = next(m[2] for t, m in events if t == 0 and m[0] & 240 == 144)
            controls = [v for t, v in expression_levels(events) if t <= tick]
            return velocity * (controls[-1] if controls else 127) / 127
        original, actual = messages(base), messages(score)
        self.assertGreater(sounding(actual, 0), sounding(original, 0))
        self.assertAlmostEqual(sounding(original, 950), sounding(actual, 950), delta=1)
        self.assertEqual(velocities(original)[1:], velocities(actual)[1:])

    def test_first_mark_only_on_a_tie_and_under_channel_pressure(self):
        from test_midi_articulation_gate import document
        tied = document(1, tied=True)
        tied['pages'][0]['score']['notes'][1]['articulations'] = 2
        self.assertEqual([107], velocities(messages(tied)))
        tied['pages'][0]['score']['notes'][0]['articulations'] = 0
        self.assertEqual([80], velocities(messages(tied)))

        score = marked(0, level(-8, count=2), dict(ramp(), staffCount=2))
        page = score['pages'][0]
        for row in page['events'] + page['score']['notes']:
            row['staffCount'] = 2
        for i in range(2, 20):
            page['events'].append(dict(page['events'][0], sourceNoteIndex=i, midi=39+i, staffIndex=1))
            page['score']['notes'].append(dict(page['score']['notes'][0], staffIndex=1, articulations=1))
        controls = expression_levels(messages(score))
        self.assertTrue(controls)
        self.assertEqual(18, velocities(messages(score)).count(107))
        for n in page['score']['notes']:
            n['articulations'] = 0
        self.assertEqual(expression_levels(messages(score)), controls)
