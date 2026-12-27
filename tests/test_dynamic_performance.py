# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Original short rendered controls through both preview consumers and the Java routes."""
import copy
import unittest

from sheet_music_recognition import audio, midi
from test_expressive_performance import document, expression, fermata
from test_unpitched_exports import unpitched


def level(db, pos=.1, staff=0, count=1, **options):
    return dict(measureIndex=0, positionInMeasure=pos, staffIndex=staff, staffCount=count,
                decibels=db, direction=0, **options)


def ramp(direction=1, end=.9, **options):
    return dict(level(0), direction=direction, endMeasureIndex=0, endPosition=end, **options)


def fixture(*marks, expressions=()):
    score = document(expressions)
    page = score['pages'][0]
    page['score']['dynamicChanges'] = list(marks)
    for i, note in enumerate(page['events']):
        note.update(measureIndex=0, sourceNoteIndex=i)
    return score


def messages(score):
    before = copy.deepcopy(score)
    _, events, _ = midi.performance_events(score)
    if score != before:
        raise AssertionError('Modified written score')
    return [(tick, msg) for tick, _, msg in events]


def velocities(events):
    return [msg[2] for tick, msg in events if msg[0] & 240 == 144]


def expression_levels(events):
    return [(tick, msg[2]) for tick, msg in events if msg[0] & 240 == 176 and msg[1] == 11]


class DynamicPerformanceTest(unittest.TestCase):
    def test_disconnected_pages_do_not_inherit_levels_or_finished_hairpins(self):
        for initial in ([level(-12)], [level(-12), ramp(end=1.)]):
            pages = [fixture(*initial)['pages'][0], fixture()['pages'][0],
                     fixture(level(6, .9))['pages'][0], fixture()['pages'][0]]
            for i, page in enumerate(pages):
                page['sourcePage'] = i+1
                page['score']['firstMeasureNumber'] = i+1
            first = velocities(messages(dict(pages=pages[:1])))
            tail = velocities(messages(dict(pages=pages[2:])))
            self.assertEqual([80, 113, 113, 113], tail)
            self.assertEqual(first+tail, velocities(messages(dict(pages=[pages[0], *pages[2:]]))))
            self.assertNotEqual(80, velocities(messages(dict(pages=pages)))[4])
            for i, page in enumerate(pages):
                page['score']['clockContextSource'] = dict(origin=dict(
                    documentSha256=('a' if i<2 else 'b')*64, physicalPageIndex=i, physicalPageCount=4))
            self.assertEqual(tail, velocities(messages(dict(pages=pages)))[4:])

    def test_retained_clock_and_carry_across_pages(self):
        score = fixture(level(-12), level(6, .9))
        score['pages'].append(fixture()['pages'][0])
        self.assertEqual([40, 113, 80, 80], velocities(messages(score)))
        score['pages'][1]['score']['firstMeasureNumber'] = 2
        expected = [40, 113, 113, 113]
        self.assertEqual(expected, velocities(messages(score)))
        self.assertEqual(expected, velocities(audio._sample_events(score, 120)[0]))

    def test_two_hands_independent_and_shared(self):
        score = fixture(level(-8, count=2), level(6, staff=1, count=2))
        page = score['pages'][0]
        for seq in (page['score']['notes'], page['events']):
            for n in seq:
                n['staffCount'] = 2
            seq.extend(dict(n, staffIndex=1) for n in seq[:])
        for i in (2, 3):
            page['events'][i].update(sourceNoteIndex=i, midi=52+i)
        self.assertEqual([113, 50, 113, 50], velocities(messages(score)))
        page['score']['dynamicChanges'] = [level(-12, count=2, sharedStaffs=True)]
        self.assertEqual([40]*4, velocities(messages(score)))

    def test_route_restores_source_level_and_fermata(self):
        for expressions in ([], [fermata()]):
            score = fixture(level(6, .9), expressions=expressions)
            score['pages'][0]['score']['playbackDirections'] = [
                dict(measureBoundary=0, kind=4), dict(measureBoundary=1, kind=5)]
            events = messages(score)
            self.assertEqual([80, 113, 80, 113], velocities(events))
            first = 1920 if expressions else 960
            self.assertEqual([0, first, first+960, 2*first+960],
                             [t for t, m in events if m[0] & 240 == 144])

    def test_wedge_targets_printed_level_and_resets_channel(self):
        score = fixture(level(-12), ramp(), level(3, .9))
        events = messages(score)
        levels = expression_levels(events)
        self.assertEqual([95, 95], velocities(events))
        self.assertAlmostEqual(40, levels[0][1]*95/127, delta=1)
        self.assertEqual((960, 127), levels[-1])
        self.assertEqual(sorted(levels, key=lambda row: row[1]), levels)

    def test_hold_does_not_advance_hairpin_or_retrigger_tie(self):
        score = fixture(ramp(end=1.), expressions=[fermata()])
        events = messages(score)
        self.assertFalse(any(960 < tick < 1920 for tick, _ in expression_levels(events)))
        score = fixture(ramp(-1, end=1.))
        score['pages'][0]['events'][1].update(midi=69, tiedFromPrevious=True)
        events = messages(score)
        self.assertEqual([80], velocities(events))
        self.assertAlmostEqual(90, expression_levels(events)[-1][1], delta=1)

    def test_attack_stays_local_under_soft_level(self):
        events = messages(fixture(level(-12), expressions=[expression('SFORZATO', scope='NOTE')]))
        first, second = velocities(events)
        self.assertGreater(first, 60)
        self.assertEqual(40, second)
        self.assertIn(79, [v for _, v in expression_levels(events)])

    def test_ambiguous_column_and_invalid_records_do_not_guess(self):
        score = fixture(level(-12), level(6, staff=1), level(float('nan')), ramp(end=.1))
        score['pages'][0]['score']['notes'][1]['positionInMeasure'] = .1
        self.assertEqual([80, 80], velocities(messages(score)))

    def test_channel_pressure_preserves_polyphony(self):
        score = fixture(level(-8), ramp())
        page = score['pages'][0]
        for i in range(18):
            page['events'].append(dict(page['events'][0], sourceNoteIndex=i+2, midi=30+i))
            page['score']['notes'].append(dict(page['score']['notes'][0]))
        self.assertEqual([50]*19 + [71], velocities(messages(score)))

    def test_percussion_obeys_explicit_preview_policy(self):
        score = fixture(level(-12))
        score['pages'][0]['events'] = [unpitched(measureIndex=0, sourceNoteIndex=0)]
        _, events, _ = midi.performance_events(score, unpitched_preview=midi.UnpitchedMidiPreview(37, 80, .05))
        self.assertEqual([40], [m[2] for _, _, m in events if m[0] == 153])
        events, _ = audio._sample_events(score, 120, unpitched_preview=audio.UnpitchedAudioPreview())
        self.assertAlmostEqual(10**(-12/40), events[0][1].gain)


    def test_packed_attack_preserves_loud_front_before_settled_level(self):
        events = messages(fixture(level(3), level(-8)))
        self.assertEqual([95, 50], velocities(events))
        self.assertIn((72, 67), expression_levels(events))

    def test_shape_tracks_elapsed_time_through_tempo_change(self):
        score = fixture(ramp(end=1., fixedTarget=True, decibels=6))
        score['pages'][0]['score']['tempoChanges'] = [
            dict(measureIndex=0, positionInMeasure=.5, bpm=60, beatUnit=1)]
        levels = expression_levels(messages(score))
        # The second attack occurs one second into a three-second ramp.
        self.assertEqual(2, len(velocities(messages(score))))
        self.assertAlmostEqual(80*10**(2/40), velocities(messages(score))[1] *
                               next(v for t, v in levels if t == 960)/127, delta=1)

    def test_bad_identity_and_estimated_clocks_abstain(self):
        for changes in (dict(sourceNoteIndex=1), dict(durationFallback=True), dict(sourceNoteIndex=None)):
            score = fixture(level(-12))
            score['pages'][0]['events'][0].update(changes)
            self.assertEqual([80, 80], velocities(messages(score)))

    def test_restarted_soft_level_is_not_a_packed_attack(self):
        score = fixture(level(6))
        score['pages'].append(fixture(level(-12))['pages'][0])
        self.assertEqual([113, 113, 40, 40], velocities(messages(score)))
