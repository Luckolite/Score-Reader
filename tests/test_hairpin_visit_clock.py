# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""A repeat cuts a crescendo according to elapsed source time, excluding holds."""
import copy
import struct
import unittest
from sheet_music_recognition.midi import performed_document, performance_events


def source(fermata=False):
    notes, events = [], []
    for bar in range(4):
        for staff in range(2):
            notes.append(dict(measureIndex=bar, staffIndex=staff, staffCount=2,
                              positionInMeasure=.25, articulations=0))
            events.append(dict(measureIndex=bar, sourceNoteIndex=len(events), startBeat=4*bar,
                               durationBeats=4, durationFallback=False, tiedFromPrevious=False,
                               staffIndex=staff, staffCount=2, midi=72-12*staff))
    markings = []
    if fermata:
        bits = struct.unpack('>i', struct.pack('>f', .25))[0]
        markings.append(dict(eventId='hold', kind='FERMATA', staffIndex=0, staffCount=2,
                             start=dict(measureIndex=1, quarterBeatOffset=0),
                             end=dict(measureIndex=2, quarterBeatOffset=0), scope='NOTE',
                             targetEventId=f'printed-attack:1:0:2:{bits}',
                             strength='UNSPECIFIED', qualifierText='',
                             evidence=[dict(sourceId='fermata-raw-ink', pageIndex=0, visualX=.25,
                                            staffIndex=0, staffCount=2, printedText='FERMATA')]))
    ramp = dict(measureIndex=0, positionInMeasure=.25, staffIndex=1, staffCount=2,
                endMeasureIndex=3, endPosition=1., direction=1, fixedTarget=True, decibels=6)
    score = dict(notes=notes, expressiveEvents=markings, firstMeasureNumber=1,
                 playbackDirections=[dict(measureBoundary=1, kind=4), dict(measureBoundary=3, kind=5)],
                 tempoChanges=[dict(measureIndex=1, positionInMeasure=0, bpm=120)],
                 dynamicChanges=[dict(ramp, direction=0, decibels=-9), ramp])
    return dict(pages=[dict(measureBeats=[4]*4, totalBeats=16, events=events, score=score)])


class HairpinVisitClockTests(unittest.TestCase):
    def test_jump_uses_source_elapsed_time_even_with_fermata(self):
        # Four beats at 60 then twelve at 120 take ten active seconds.
        # The first run ends after eight seconds and re-enters at four.
        for held in (False, True):
            doc = source(held)
            before = copy.deepcopy(doc)
            played, _, _ = performed_document(doc, 60)
            curves = [c for c in played['_dynamicCurves'] if c[2] < c[3]]
            self.assertTrue(all(c[:2] == (2, 1) for c in curves))
            self.assertAlmostEqual(3., curves[-2 if not held else -3][-1])
            self.assertAlmostEqual(-3., curves[-1 if not held else -2][-2])
            self.assertAlmostEqual(6., curves[-1][-1])
            self.assertEqual(before, doc)

    def test_unchanged_lane_and_same_attack_level_on_each_visit(self):
        _, events, _ = performance_events(source(), 60)
        cc, lower, upper = {}, [], []
        for tick, order, data in sorted(events, key=lambda item: item[:2]):
            kind, channel = data[0] & 240, data[0] & 15
            if kind == 176 and data[1] == 11:
                cc[channel] = data[2] / 127
            if kind == 144:
                (lower if data[1] == 60 else upper).append(data[2]*cc.get(channel, 1.))
        self.assertEqual([80]*6, upper)
        self.assertAlmostEqual(80*10**(-3/40), lower[1], delta=1.)
        self.assertAlmostEqual(lower[1], lower[3], delta=1.)
