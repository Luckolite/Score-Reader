# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import unittest

from sheet_music_recognition.clef_continuity import resolve


def page(index, clefs=(30, 24, 18), *, document='a'):
    notes, events = [], []
    for m in range(2):
        for staff, clef in enumerate(clefs):
            note = dict(measureIndex=m, staffCount=3, staffIndex=staff, staffStep=0,
                        clefBottomDiatonic=clef, writtenAccidental=2)
            notes.append(note)
            events.append(dict(measureIndex=m, staffCount=3, staffIndex=staff,
                               clefInferred=clef == -1, sourceNoteIndex=len(events),
                               midi=(64,43,43)[staff]))
    origin = dict(documentSha256=document*64, rasterSha256='b'*64,
                  physicalPageCount=4, physicalPageIndex=index, width=200, height=100)
    return dict(sourcePage=index+1, events=events, score=dict(
        notes=notes, measures=[{}, {}], clockContextSource=dict(origin=origin)))


class DocumentClefContinuityTest(unittest.TestCase):
    def test_resolves_unmarked_ensemble_from_agreeing_neighbors(self):
        pages = [page(0), page(1, (-1, -1, -1)), page(2)]
        revised = resolve(pages, -1)
        self.assertEqual([30,24,18]*2, [n['clefBottomDiatonic'] for n in revised[1]['score']['notes']])
        self.assertEqual([64,53,43]*2, [e['midi'] for e in revised[1]['events']])
        self.assertEqual([-1]*6, [n['clefBottomDiatonic'] for n in pages[1]['score']['notes']])
        self.assertIs(pages[0], revised[0])
        self.assertIs(pages[2], revised[2])

    def test_rejects_gap_conflict_or_numbered_restart(self):
        a,b,c = page(0),page(1,(-1,-1,-1)),page(2)
        for end in (page(3), page(2, (30, 26, 18)), page(2, document='c')):
            self.assertIs(b, resolve([a,b,end],0)[1])
        c['score']['firstMeasureNumber'] = 1
        self.assertIs(b, resolve([a,b,c],0)[1])

    def test_does_not_change_a_lane_with_unowned_or_respelled_events(self):
        a,b,c = page(0),page(1,(-1,-1,-1)),page(2)
        b['events'][4]['midi'] = 44
        corrected = resolve([a,b,c],0)[1]
        self.assertEqual([-1,-1], [corrected['score']['notes'][i]['clefBottomDiatonic'] for i in (1,4)])
        self.assertEqual([18,18], [corrected['score']['notes'][i]['clefBottomDiatonic'] for i in (2,5)])
