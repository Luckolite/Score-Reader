# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Independent stem rhythms that meet at one written unison."""
import tempfile
import unittest
from pathlib import Path
from xml.etree import ElementTree as ET

from sheet_music_recognition._musicxml_voice_evidence import opposed_beamed_voices, opposed_unisons, shared_head_voices
from sheet_music_recognition.musicxml import write_musicxml
from sheet_music_recognition.musicxml_notation import ticks


class SharedHeadVoicesTest(unittest.TestCase):
    def setUp(self):
        notes, events = [], []
        self.page = dict(events=events, measureBeats=[4], score=dict(notes=notes))

        def add(at, duration, step, midi, stem):
            base = dict(measureIndex=0, staffIndex=0, staffCount=1)
            events.append(dict(base, sourceNoteIndex=len(notes), midi=midi, startBeat=at, durationBeats=duration))
            notes.append(dict(base, positionInMeasure=.1 + at * .2, pageY=.5 - step * .02,
                              staffStep=step, stemDirection=stem, clefBottomDiatonic=30,
                              beamCount=int(duration == .5), unbeamedDurationBeats=int(duration)))

        for beat in range(4):
            add(beat, 1, 0, 64, 1)
            add(beat, 1, 7, 76, 1)
        add(0, .5, 2, 67, -1)
        add(.5, .5, 3, 69, -1)
        add(1, 1, 2, 67, -1)
        add(2, 1, 1, 65, -1)
        add(3, 1, 0, 64, -1)

    def test_aligned_grand_staff_parts_preserve_chords_and_reject_ambiguous_stems(self):
        notes = [dict(measureIndex=0, staffIndex=0, staffCount=2, positionInMeasure=.25,
                      pageY=.5 - step * .02, staffStep=step, stemDirection=stem)
                 for step, stem in [(7, 1), (3, -1), (5, 1)]]
        page = dict(events=[dict(n, sourceNoteIndex=i) for i, n in enumerate(notes)])
        clocks = [(0, ticks(1), False)] * 3
        self.assertEqual(opposed_beamed_voices(page, notes, clocks, []), {0: -1, 1: 1, 2: -1})
        for key, value in [('stemDirection', 1), ('pageY', .2), ('staffStep', 6),
                           ('positionInMeasure', .4), ('crossStaffBeam', True), ('staffIndex', 1)]:
            altered = [notes[0], dict(notes[1], **{key: value}), notes[2]]
            self.assertFalse(opposed_beamed_voices(page, altered, clocks, []), key)
        self.assertFalse(opposed_beamed_voices(page, notes, clocks, [([[0, 1]], [], None)]))

    def test_closing_compound_pair_needs_an_observed_eighth_rest(self):
        notes = [dict(measureIndex=0, staffIndex=0, staffCount=3, positionInMeasure=.86,
                      pageY=.5 - step * .02, staffStep=step, stemDirection=stem, beamCount=1)
                 for step, stem in [(8, 1), (6, -1)]]
        events = [dict(n, sourceNoteIndex=i) for i, n in enumerate(notes)]
        meter = dict(measureIndex=0, numerator=6, denominator=8)
        rest = dict(measureIndex=0, staffIndex=0, staffCount=3, positionInMeasure=.67, durationBeats=.5)
        page = dict(events=events, score=dict(meterChanges=[meter], rests=[rest]))
        clocks = [(ticks(2.5), ticks(.5), False)] * 2
        self.assertEqual(opposed_beamed_voices(page, notes, clocks, [], [0, 3]), {0: -1, 1: 1})
        page['score']['rests'] = []
        self.assertFalse(opposed_beamed_voices(page, notes, clocks, [], [0, 3]))

    def sides(self):
        clocks = [(ticks(n['startBeat']), ticks(n['durationBeats']), False) for n in self.page['events']]
        return shared_head_voices(self.page, self.page['score']['notes'], clocks, [0, 4])

    def test_chord_and_melody_keep_their_voices_when_values_converge(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'score.musicxml'
            for reverse in (False, True):
                if reverse:
                    self.page['events'].reverse()
                write_musicxml(dict(pages=[self.page]), path)
                notes = ET.parse(path).findall('part/measure/note')
                self.assertEqual([n.findtext('voice') for n in notes], ['1'] * 8 + ['2'] * 5)
                self.assertEqual([n.find('chord') is not None for n in notes], [False, True] * 4 + [False] * 5)
                self.assertEqual([int(n.findtext('duration')) for n in notes],
                                 [ticks(1)] * 8 + [ticks(.5)] * 2 + [ticks(1)] * 3)

    def test_ambiguous_heads_or_incomplete_parts_do_not_claim_the_bar(self):
        self.assertEqual(len(self.sides()), 13)
        notes, events = self.page['score']['notes'], self.page['events']
        for row, key, value in ((notes[-1], 'pageY', .51), (notes[-1], 'stemDirection', 1),
                                (notes[-1], 'positionInMeasure', .74), (notes[0], 'crossStaffBeam', True),
                                (notes[1], 'tupletDivisor', 3), (events[0], 'sourceNoteIndex', 1),
                                (events[-1], 'midi', 65), (events[-2], 'durationBeats', .5),
                                (events[9], 'startBeat', .25), (events[3], 'durationBeats', 2)):
            saved = row.copy()
            row[key] = value
            self.assertFalse(self.sides(), key)
            row.clear()
            row.update(saved)

    def test_isolated_unison_keeps_both_stems_when_the_bar_is_incomplete(self):
        events = self.page['events']
        events[:] = [events[6], events[-1]]
        self.assertFalse(self.sides())
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'unison.musicxml'
            for _ in range(2):
                events.reverse()
                write_musicxml(dict(pages=[self.page]), path)
                notes = ET.parse(path).findall('part/measure/note[pitch]')
                self.assertEqual([(n.findtext('voice'), n.findtext('stem')) for n in notes],
                                 [('1', 'up'), ('2', 'down')])
                self.assertFalse(any(n.find('chord') is not None for n in notes))

    def test_isolated_unison_requires_two_unique_opposing_owners(self):
        events, notes = self.page['events'], self.page['score']['notes']
        events[:] = [events[6], events[-1]]
        clocks = [(ticks(3), ticks(1), False)] * 2
        self.assertEqual(opposed_unisons(self.page, notes, clocks), {0: -1, 1: 1})
        for obj, key, value in ((notes[-1], 'pageY', .51), (notes[-1], 'stemDirection', 1),
                                (notes[-1], 'staffStep', 1), (notes[-1], 'crossStaffBeam', True),
                                (events[-1], 'midi', 65), (events[-1], 'sourceNoteIndex', 6)):
            saved = obj.copy()
            obj[key] = value
            self.assertFalse(opposed_unisons(self.page, notes, clocks), key)
            obj.clear()
            obj.update(saved)
        self.assertFalse(opposed_unisons(self.page, notes, [clocks[0], (ticks(3), ticks(.5), False)]))
        events.append(dict(events[-1]))
        self.assertFalse(opposed_unisons(self.page, notes, clocks + [clocks[-1]]))
