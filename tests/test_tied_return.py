# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
import unittest

from sheet_music_recognition.midi import performance_events
from test_expressive_performance import expression
from test_navigation_midi import document, note, direction


def score(mark, inside=False):
    route = [direction(1, 4), direction(2, 5)]
    if inside:
        route = [dict(measureBoundary=1, kind=0, details=dict(eventId='segno', quarterBeatOffset=.5)),
                 direction(2, 8)]
    events = [note(0, 64, 4), note(4, 64, 4, True), note(8, 71, 4)]
    notes = []
    for i, event in enumerate(events):
        event.update(measureIndex=i, sourceNoteIndex=i)
        notes.append(dict(measureIndex=i, positionInMeasure=.1, staffIndex=0, staffCount=1,
                          staffStep=0, clefBottomDiatonic=30, writtenAccidental=2,
                          articulations=(1, mark, 0)[i]))
    doc = document([4, 4, 4], events, route)
    doc['pages'][0]['score'].update(notes=notes, expressiveEvents=[expression('RITARDANDO', 0, 4)])
    return doc


def play(doc):
    before = copy.deepcopy(doc)
    _, messages, _ = performance_events(doc)
    assert doc == before
    return ([(t, msg[1], msg[2]) for t, _, msg in messages if msg[0] & 240 == 144 and msg[2]],
            [t for t, _, msg in messages if msg[0] & 240 == 128])


class TiedReturnTest(unittest.TestCase):
    def test_first_pass_sustains_second_visit_uses_its_own_head(self):
        on, off = play(score(2))
        self.assertEqual(3, len(on))
        self.assertEqual(off[0], on[1][0])
        self.assertGreater(on[0][2], 80)
        self.assertGreater(on[1][2], on[0][2])
        self.assertEqual(80, on[2][2])

    def test_return_staccato_gates_the_new_attack_only(self):
        on, off = play(score(4))
        self.assertEqual(off[0], on[1][0])
        self.assertAlmostEqual(off[1], (on[2][0] + on[1][0])/2, delta=1)

    def test_written_return_figure_belongs_to_the_return(self):
        on, _ = play(score(64))
        self.assertEqual([64, 65, 64, 62, 64, 71], [p for _, p, _ in on])

    def test_partial_entry_or_unowned_head_cannot_borrow_either_mark(self):
        for reason in ('inside', 'stale', 'nearby'):
            with self.subTest(reason=reason):
                doc = score(2, inside=reason == 'inside')
                head = doc['pages'][0]['events'][1]
                if reason == 'stale':
                    head['sourceNoteIndex'] = 99
                if reason == 'nearby':
                    head.update(startBeat=4.02, durationBeats=3.98)
                on, _ = play(doc)
                self.assertEqual(80, on[1][2])
