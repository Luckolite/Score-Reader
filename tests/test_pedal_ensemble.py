# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Independent written staves must not inherit the piano's sustain controller."""
import unittest
from sheet_music_recognition.midi import performance_events
from sheet_music_recognition.performance import _pedal_pair


def mark(kind, name, staff, beat=0):
    label = kind == 'UNRESOLVED_DIRECTION'
    source = 'printed-staff-label' if label else 'original-pedal'
    return dict(eventId=name, kind=kind, staffIndex=staff, staffCount=3,
                scope='PART', start=dict(measureIndex=0, quarterBeatOffset=beat),
                end=None, targetEventId=None, strength='UNSPECIFIED',
                qualifierText=source if label else '',
                evidence=[dict(sourceId=source, printedText=name, pageIndex=0,
                               visualX=.1, staffIndex=staff, staffCount=3)])


def ensemble():
    marks = [mark('UNRESOLVED_DIRECTION', 'Flute', 0),
             mark('UNRESOLVED_DIRECTION', 'Piano', 1),
             mark('PEDAL_DOWN', 'down', 2), mark('PEDAL_UP', 'up', 2, 3)]
    heads = [dict(measureIndex=0, positionInMeasure=.1, staffIndex=staff,
                  staffCount=3, articulations=0) for staff in range(3)]
    notes = [dict(startBeat=0, durationBeats=2, staffIndex=staff, midi=74-12*staff,
                  staffCount=3, tiedFromPrevious=False, durationFallback=False,
                  sourceNoteIndex=staff) for staff in range(3)]
    return dict(printedGrandStaff=dict(staffCount=3, upperStaffIndex=1, lowerStaffIndex=2),
                measureBeats=[4], totalBeats=4, events=notes,
                score=dict(firstMeasureNumber=1, notes=heads, tempoChanges=[], expressiveEvents=marks,
                           playbackDirections=[dict(measureBoundary=0, kind=4),
                                               dict(measureBoundary=1, kind=5)]))


class EnsemblePedalTests(unittest.TestCase):
    def test_repeat_releases_only_the_two_piano_staves(self):
        ppq, events, _ = performance_events(dict(pages=[ensemble()]))
        channels = {data[1]: data[0] & 15 for _, _, data in events if data[0] & 240 == 144}
        controllers = [(tick / ppq, data[0] & 15, data[2]) for tick, _, data in events
                       if data[0] & 240 == 176 and data[1] == 64]
        self.assertNotIn(channels[74], {ch for _, ch, _ in controllers})
        for pitch in (62, 50):
            self.assertEqual([(0, 127), (3, 0), (4, 127), (7, 0)],
                             [(t, v) for t, ch, v in controllers if ch == channels[pitch]])

    def test_missing_brace_changed_roster_or_split_caption_abstains(self):
        first = ensemble()
        controls = [dict(staffCount=3, staffIndex=2)]
        later = ensemble()
        self.assertEqual((1, 2, 3), _pedal_pair([first, later], controls))
        for name in ('Flute / Piano', 'Piano', 'Oboe'):
            later['score']['expressiveEvents'][0]['evidence'][0]['printedText'] = name
            self.assertIsNone(_pedal_pair([first, later], controls))
        later = ensemble()
        later.pop('printedGrandStaff')
        self.assertIsNone(_pedal_pair([first, later], controls))
        self.assertIsNone(_pedal_pair([first], [dict(staffCount=3, staffIndex=0)]))

    def test_empty_edges_use_the_first_audible_roster_without_skipping_gaps(self):
        page = ensemble()
        empty = dict(score=dict(measures=[], notes=[], rests=[], firstMeasureNumber=0,
                                clockContextSource=dict(origin={'physicalPageIndex': 0}, missing=[])),
                     events=[], measureBeats=[], totalBeats=0.)
        controls = [dict(staffCount=3, staffIndex=2)]
        self.assertEqual((1, 2, 3), _pedal_pair([empty, page, empty], controls))
        self.assertIsNone(_pedal_pair([page, empty, page], controls))
        self.assertEqual(performance_events(dict(pages=[page])),
                         performance_events(dict(pages=[page, empty])))
