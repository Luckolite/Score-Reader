# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
import unittest
from sheet_music_recognition.printed_tab_capo import apply_capo
from test_printed_tab_capo import page


class CapoOwnerTest(unittest.TestCase):
    def test_ambiguous_or_contradictory_ownership_does_not_retune(self):
        for fault in ('staff', 'bar', 'duplicate', 'unpitched', 'clef', 'owner', 'header', 'row'):
            with self.subTest(fault=fault):
                p = page(3, 1, 3)
                event = p['events'][0]
                event.update(staffCount=1, staffIndex=0, measureIndex=0)
                if fault == 'staff':
                    event.update(staffIndex=1, staffCount=2)
                elif fault == 'bar':
                    event.update(measureIndex=1)
                elif fault == 'duplicate':
                    p['events'].append(dict(event))
                elif fault == 'unpitched':
                    event.update(kind='UNPITCHED', displayStep='E', displayOctave=4)
                    del event['midi']
                elif fault == 'clef':
                    event.update(clefBottomDiatonic=18)
                elif fault == 'owner':
                    event.update(sourceNoteIndex=1)
                else:
                    mark = p['score']['expressiveEvents'][int(fault == 'row')]
                    mark['evidence'][0].update(staffIndex=1, staffCount=2)
                doc = dict(pages=[p])
                self.assertEqual(copy.deepcopy(doc), apply_capo(doc))

    def test_new_arrangement_starts_with_its_own_key(self):
        for last in (page(8, 1, 3), page(9, 4, 3)):
            pages = [page(5, 1, 3), page(6, 2, -2), page(7, 3, -2), last]
            for p in pages:
                p['score']['notes'][0].update(staffStep=1)
            pages[0]['score']['keyChanges'] = [dict(measureIndex=0, fifths=1)]
            result = apply_capo(dict(pages=pages))['pages']
            self.assertEqual([57, 57, 57, 56], [p['events'][0]['midi'] for p in result])
            pages[2]['score']['keyChanges'] = [dict(measureIndex=0, fifths=0)]
            result = apply_capo(dict(pages=pages))['pages']
            self.assertEqual([57, 57, 56, 56], [p['events'][0]['midi'] for p in result])
