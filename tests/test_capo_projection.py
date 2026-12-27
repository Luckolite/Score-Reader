# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
import unittest

from sheet_music_recognition.printed_tab_capo import apply_capo
from test_printed_tab_capo import page


class CapoProjectionTest(unittest.TestCase):
    def test_bound_origin_can_contradict_a_stale_header_and_row(self):
        first, second = page(3, 1, 3), page(4, 2, -2)
        first['score']['clockContextSource'] = dict(origin=dict(physicalPageIndex=4))
        second['score']['clockContextSource'] = dict(origin=dict(physicalPageIndex=5))
        doc = dict(pages=[first, second])
        self.assertIs(doc, apply_capo(doc))

    def test_one_based_source_page_still_maps_to_a_zero_based_origin(self):
        first = page(3, 1, 3)
        first.update(sourcePage=4)
        first['score']['clockContextSource'] = dict(origin=dict(physicalPageIndex=3))
        self.assertEqual(58, apply_capo(dict(pages=[first]))['pages'][0]['events'][0]['midi'])

    def test_malformed_page_or_anchor_cannot_claim_a_source(self):
        for key, value in [('pageIndex', True), ('pageIndex', -1), ('measureIndex', False)]:
            with self.subTest(key=key, value=value):
                p = page(3, 1, 3)
                for e in p['score']['expressiveEvents']:
                    if key == 'pageIndex':
                        e['evidence'][0][key] = value
                    else:
                        e['start'][key] = value
                doc = dict(pages=[p])
                self.assertIs(doc, apply_capo(doc))

    def test_unordered_key_marks_follow_measure_order(self):
        p = page(3, 1, 3)
        p['measureBeats'] = [4, 4]
        for e in p['score']['expressiveEvents']:
            e['end']['measureIndex'] = 2
        p['score']['notes'][0].update(staffStep=1, measureIndex=1)
        p['score']['keyChanges'] = [dict(measureIndex=1, fifths=0), dict(measureIndex=0, fifths=1)]
        doc = dict(pages=[p])
        before = copy.deepcopy(doc)
        self.assertEqual(56, apply_capo(doc)['pages'][0]['events'][0]['midi'])
        self.assertEqual(before, doc)

    def test_competing_headers_and_rows_preserve_input(self):
        for index in (0, 1):
            p = page(3, 1, 3)
            marks = p['score']['expressiveEvents']
            marks.append(marks[index])
            doc = dict(pages=[p])
            self.assertIs(doc, apply_capo(doc))

    def test_contradictory_bound_header_breaks_retuning_and_carry(self):
        for fault in ('number', 'restart', 'ordinal', 'count', 'invalid'):
            with self.subTest(fault=fault):
                first, second = page(3, 1, 3), page(4, 2, -2)
                first['sourcePage'], second['sourcePage'] = 4, 5
                first['score']['firstMeasureNumber'] = 1
                origin = dict(physicalPageIndex=3, physicalPageCount=8)
                first['score']['clockContextSource'] = dict(origin=origin)
                if fault == 'number':
                    first['score']['firstMeasureNumber'] = 9
                elif fault == 'restart':
                    first['score']['expressiveEvents'][0]['targetEventId'] = '9:3'
                elif fault == 'ordinal':
                    first['sourcePage'] = 3
                elif fault == 'count':
                    origin['physicalPageCount'] = 3
                else:
                    origin['physicalPageCount'] = True
                doc = dict(pages=[first, second])
                self.assertIs(doc, apply_capo(doc))

    def test_split_system_advances_by_written_bars_and_keeps_physical_row_owners(self):
        for opening, number, expected in ((False, 2, 58), (False, 3, 56), (True, 2, 58)):
            with self.subTest(opening=opening, number=number):
                first, second = page(3, 1, 3), page(4, number, -2)
                beats = [1, 2, 2] if opening else [2, 2]
                first.update(measureBeats=beats, printedMeasureContinuations=[len(beats)-1])
                score = first['score']
                score.update(openingPickup=opening,
                             measures=[dict(top=.2*i, bottom=.2*i+.1) for i in range(len(beats))])
                score['notes'][0]['measureIndex'] = len(beats)-1
                for mark in score['expressiveEvents']:
                    mark['end']['measureIndex'] = len(beats)
                score['expressiveEvents'][1]['start']['measureIndex'] = len(beats)-1
                doc = dict(pages=[first, second])
                before = copy.deepcopy(doc)
                result = apply_capo(doc)['pages']
                self.assertEqual([58, expected], [p['events'][0]['midi'] for p in result])
                self.assertEqual(before, doc)
                score['measures'][-1]['top'] = .05
                self.assertEqual(56, apply_capo(doc)['pages'][1]['events'][0]['midi'])

    def test_pickup_only_page_does_not_lend_a_capo_to_a_new_start(self):
        first, second = page(3, 1, 3), page(4, 2, -2)
        first['score']['openingPickup'] = True
        played = apply_capo(dict(pages=[first, second]))['pages']
        self.assertEqual([58, 56], [p['events'][0]['midi'] for p in played])
