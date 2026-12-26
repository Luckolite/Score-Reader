# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Adjacent labels cannot override contradictory retained document identity."""
import unittest
from sheet_music_recognition.boundary_ties import resolve_boundary_ties
from sheet_music_recognition.navigation import source_pages_adjacent
from sheet_music_recognition.signature_context import openings
from sheet_music_recognition.printed_tab_capo import apply_capo
from test_boundary_ties import document
from test_printed_tab_capo import page


def bind(pages, **change):
    for i, item in enumerate(pages):
        origin = dict(documentSha256='a' * 64, physicalPageIndex=i, physicalPageCount=4)
        if i:
            origin.update(change)
        item['score']['clockContextSource'] = dict(origin=origin)


class PageIdentityTest(unittest.TestCase):
    def test_contradictory_origin_prevents_ties(self):
        for change in (dict(documentSha256='b' * 64), dict(physicalPageIndex=3),
                       dict(physicalPageCount=5)):
            with self.subTest(change=change):
                doc = document()
                bind(doc['pages'], **change)
                resolved = resolve_boundary_ties(doc)
                self.assertFalse(resolved['pages'][1]['events'][0]['tiedFromPrevious'])

    def test_foreign_page_cannot_borrow_a_courtesy_or_capo(self):
        pages = [page(1, 1, 3), page(2, 2, -2)]
        bind(pages, documentSha256='b' * 64)
        pages[0]['score']['keyChanges'] = [dict(measureIndex=1, fifths=1)]
        self.assertEqual([0, 0], [key for _, key, _ in openings(pages, 0)])
        self.assertEqual(56, apply_capo(dict(pages=pages))['pages'][1]['events'][0]['midi'])

    def test_legacy_and_compatible_origins_preserve_valid_continuations(self):
        for state in ('legacy', 'unknown', 'same'):
            pages = document()['pages']
            if state != 'legacy':
                bind(pages)
            if state == 'unknown':
                pages[1]['score']['clockContextSource']['origin'].update(
                    documentSha256='', physicalPageIndex=-1, physicalPageCount=0)
            self.assertTrue(source_pages_adjacent(*pages))
            self.assertTrue(resolve_boundary_ties(dict(pages=pages))['pages'][1]['events'][0]['tiedFromPrevious'])
