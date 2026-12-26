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
