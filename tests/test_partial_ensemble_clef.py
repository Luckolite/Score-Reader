# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import unittest

from sheet_music_recognition.clef_continuity import resolve
from test_clef_continuity import page


class PartialEnsembleClefTest(unittest.TestCase):
    def setUp(self):
        self.pages = [page(0), page(1), page(2)]
        self.middle = self.pages[1]
        # Retain one observed C clef, leave the next head inferred by the page decoder.
        self.middle['events'][1]['midi'] = 53
        self.middle['events'][4].update(clefInferred=True)
        self.middle['score']['notes'][4]['clefBottomDiatonic'] = -1

    def test_incomplete_lane_honors_key_and_keeps_known_owner(self):
        self.middle['score']['keyChanges'] = [dict(measureIndex=1, fifths=1)]
        after = resolve(self.pages, 0)[1]
        self.assertEqual(24, after['score']['notes'][4]['clefBottomDiatonic'])
        self.assertEqual(54, after['events'][4]['midi'])
        self.assertIs(self.middle['events'][1], after['events'][1])
        self.assertIs(self.middle['score']['notes'][1], after['score']['notes'][1])
        self.assertEqual(43, self.middle['events'][4]['midi'])

    def test_explicit_placeholder_is_replaced_without_mutating_the_source(self):
        self.middle['events'][4]['clefBottomDiatonic'] = -1
        after = resolve(self.pages, 0)[1]
        self.assertEqual(24, after['events'][4]['clefBottomDiatonic'])
        self.assertEqual(-1, self.middle['events'][4]['clefBottomDiatonic'])

    def test_changed_sounding_pitch_on_a_known_head_vetoes_carry(self):
        self.middle['events'][1]['midi'] = 55
        self.assertIs(self.middle, resolve(self.pages, 0)[1])

    def test_printed_natural_retained_with_the_same_owner(self):
        self.middle['score']['notes'][4]['writtenAccidental'] = 0
        self.middle['score']['printedAccidentals'] = [dict(noteIndex=4, accidental=0)]
        self.middle['events'][1]['midi'] = 54
        after = resolve(self.pages, 1)[1]
        self.assertEqual(53, after['events'][4]['midi'])
        self.assertEqual(self.middle['score']['printedAccidentals'], after['score']['printedAccidentals'])

    def test_changed_staff_missing_page_and_conflicts_are_not_witnesses(self):
        for change in (dict(staffCount=4), dict(staffIndex=0), dict(clefBottomDiatonic=22)):
            with self.subTest(change=change):
                held = self.middle['events'][4]
                self.middle['events'][4] = dict(held, **change)
                self.assertIs(self.middle, resolve(self.pages, 0)[1])
                self.middle['events'][4] = held
        self.middle['sourcePage'] = 4
        self.assertIs(self.middle, resolve(self.pages, 0)[1])

    def test_unknown_lane_with_a_tie_or_rewritten_pitch_is_left_alone(self):
        for change in (dict(tiedFromPrevious=True), dict(midi=44), dict(writtenMidi=43), dict(boundaryTies=1)):
            held = self.middle['events'][4]
            self.middle['events'][4] = dict(held, **change)
            self.assertIs(self.middle, resolve(self.pages, 0)[1])
            self.middle['events'][4] = held

    def test_consistent_octave_shift_is_applied_once(self):
        for p in self.pages:
            for index in (1, 4):
                p['score']['notes'][index]['octaveShift'] = -1
                p['events'][index].update(octaveShift=-1, midi=31 if p is self.middle and index == 4 else 41)
        after = resolve(self.pages, 0)[1]
        self.assertEqual(24, after['score']['notes'][4]['clefBottomDiatonic'])
        self.assertEqual(41, after['events'][4]['midi'])
        self.assertEqual(-1, after['events'][4]['octaveShift'])
        self.pages[2] = page(2)
        self.assertIs(self.middle, resolve(self.pages, 0)[1])

    def test_unrelated_articulation_is_not_edited(self):
        self.middle['score']['notes'][1]['articulations'] = 32
        after = resolve(self.pages, 0)[1]
        self.assertEqual(24, after['score']['notes'][4]['clefBottomDiatonic'])
        self.assertIs(self.middle['score']['notes'][1], after['score']['notes'][1])

    def test_unknown_release_before_a_known_tie_is_never_retuned(self):
        for part in (self.middle['events'], self.middle['score']['notes']):
            part[1].update(clefBottomDiatonic=-1)
            part[4].update(clefBottomDiatonic=24, tiedFromPrevious=True)
        self.middle['events'][1].update(clefInferred=True, midi=43)
        self.middle['events'][4].update(clefInferred=False, midi=53)
        self.assertIs(self.middle, resolve(self.pages, 0)[1])
