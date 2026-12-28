# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Only a current raw-to-decoded association owns an expressive clock."""
import unittest
from sheet_music_recognition.performance import (
    _column_members, _pedal_span, _rest_column_span, perform_expressions)
from test_expressive_performance import document, fermata
from test_pedal_exports import doc, rail, bits
from test_musicxml_detail import export


def sample():
    mark = fermata()
    mark.update(scope='UNRESOLVED', start=None, end=None)
    page = document([mark])['pages'][0]
    for i, event in enumerate(page['events']):
        event.update(sourceNoteIndex=i, measureIndex=0)
    return mark, page


class ExpressionOwnershipTest(unittest.TestCase):
    def test_reordered_columns_cannot_move_a_hold_to_another_sound(self):
        for swapped in (False, True):
            mark, page = sample()
            if swapped:
                page['events'].reverse()
            self.assertEqual([] if swapped else [0], _column_members(mark, page))
            played = perform_expressions(dict(pages=[page]), 120)
            self.assertEqual(4 if swapped else 6, played['pages'][0]['totalBeats'])
            self.assertEqual(0 if swapped else 1, len(export(page).findall('.//fermata')))

    def test_rejects_mismatched_slots_and_duplicate_owners(self):
        for change in (dict(sourceNoteIndex=1), dict(sourceNoteIndex=False),
                       dict(measureIndex=1), dict(staffIndex=1, staffCount=2)):
            with self.subTest(change=change):
                mark, page = sample()
                page['events'][0].update(change)
                self.assertFalse(_column_members(mark, page))
        mark, page = sample()
        page['events'][1]['sourceNoteIndex'] = 0
        self.assertFalse(_column_members(mark, page))

    def test_evidence_and_encoded_target_must_agree(self):
        for destination in ('evidence', 'mark', 'bits'):
            mark, page = sample()
            if destination == 'bits':
                mark['targetEventId'] = f'printed-attack:0:0:1:{bits(.1) + (1 << 32)}'
            else:
                target = mark if destination == 'mark' else mark['evidence'][0]
                target.update(staffIndex=1, staffCount=2)
            self.assertFalse(_column_members(mark, page))

    def test_printed_tail_prefix_does_not_extend_to_padding_or_own_a_pedal(self):
        page = doc()['pages'][0]
        page['score']['rests'][0]['durationBeats'] = .5
        raw = page['score']['notes'][0]
        raw['followingRestBeats'] = .5
        self.assertIsNone(_rest_column_span(page, 0, 0, 1, .7, .018))
        span = _rest_column_span(page, 0, 0, 1, .7, .018, printed_tail_prefix=True)
        self.assertEqual([1, 1.5], [edge['quarterBeatOffset'] for edge in span])
        raw['followingRestBeats'] = 1
        self.assertIsNone(_rest_column_span(page, 0, 0, 1, .7, .018, printed_tail_prefix=True))

    def test_reassigned_note_cannot_time_a_pedal_or_prove_an_adjacent_rest(self):
        page = doc()['pages'][0]
        mark = rail((0, 1, bits(.2), bits(.02)), (1, 0, 0, 0))[0]
        self.assertIsNotNone(_pedal_span(mark, page))
        self.assertIsNotNone(_rest_column_span(page, 0, 0, 1, .7, .018))
        page['events'][0].update(staffIndex=1, staffCount=2)
        self.assertIsNone(_pedal_span(mark, page))
        self.assertIsNone(_rest_column_span(page, 0, 0, 1, .7, .018))
