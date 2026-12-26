# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
import unittest

from sheet_music_recognition.boundary_ties import resolve_boundary_ties
from test_boundary_ties import document
from test_page_tie_chain import example


class BoundaryOwnerTest(unittest.TestCase):
    def test_invalid_or_duplicate_owner_cannot_retarget_a_score_note(self):
        for field in (None, False, -1, 1, 5, '0'):
            with self.subTest(owner=field):
                doc = example()
                doc['pages'][1]['events'][0]['sourceNoteIndex'] = field
                before = copy.deepcopy(doc)
                self.assertEqual(before, resolve_boundary_ties(doc))
                self.assertEqual(before, doc)

    def test_a_detached_event_cannot_clear_an_unrelated_source_tie(self):
        doc = resolve_boundary_ties(example())
        page = doc['pages'][1]
        page['sourcePage'] = 4
        page['events'][0]['sourceNoteIndex'] = 1
        result = resolve_boundary_ties(doc)['pages'][1]
        self.assertFalse(result['events'][0]['tiedFromPrevious'])
        self.assertTrue(result['score']['notes'][1]['tiedFromPrevious'])

    def test_boundary_identity_cannot_override_a_different_written_owner(self):
        for field, value in [('staffCount', 2), ('staffIndex', 1), ('measureIndex', 1),
                             ('kind', 'UNPITCHED'), ('staffStep', 0), ('octaveShift', 1),
                             ('writtenAccidental', 0), ('clefBottomDiatonic', 18)]:
            with self.subTest(field=field):
                doc = example()
                doc['pages'][1]['score']['notes'][0][field] = value
                self.assertEqual(doc, resolve_boundary_ties(copy.deepcopy(doc)))

    def test_impossible_register_cannot_create_an_out_of_range_alteration(self):
        for bad in (57, 63, 72):
            with self.subTest(midi=bad):
                doc = document()
                doc['pages'][0]['events'][0]['midi'] = bad
                self.assertEqual(doc, resolve_boundary_ties(copy.deepcopy(doc)))

    def test_explicit_doubles_still_match(self):
        for midi, sign in [(58, -2), (62, 3)]:
            doc = document()
            doc['pages'][0]['events'][0].update(midi=midi, boundaryAccidental=sign)
            doc['pages'][0]['score']['notes'][0]['writtenAccidental'] = sign
            joined = resolve_boundary_ties(doc)
            self.assertTrue(joined['pages'][1]['events'][0]['tiedFromPrevious'])
            self.assertEqual(sign, joined['pages'][1]['score']['notes'][0]['writtenAccidental'])
            self.assertEqual(joined, resolve_boundary_ties(joined))

    def test_an_outgoing_owner_with_a_different_written_register_blocks_the_join(self):
        doc = example()
        doc['pages'][0]['score']['notes'][0]['staffStep'] = 5
        self.assertEqual(doc, resolve_boundary_ties(copy.deepcopy(doc)))

    def test_standalone_event_evidence_without_a_source_score_can_still_match(self):
        doc = document()
        for p in doc['pages']:
            del p['score']
            del p['events'][0]['sourceNoteIndex']
        self.assertTrue(resolve_boundary_ties(doc)['pages'][1]['events'][0]['tiedFromPrevious'])

    def test_corrupt_sounding_alias_does_not_cause_a_partial_join_or_exception(self):
        for field, value in [('midi', None), ('writtenMidi', '60'), ('midi', 128),
                             ('writtenMidi', True), ('startBeat', float('inf'))]:
            with self.subTest(field=field, value=value):
                doc = document()
                doc['pages'][0]['events'][0][field] = value
                self.assertEqual(doc, resolve_boundary_ties(copy.deepcopy(doc)))

    def test_non_finite_timing_cannot_prove_release(self):
        for index, field in [(0, 'durationBeats'), (0, 'startBeat'), (1, 'startBeat')]:
            with self.subTest(index=index, field=field):
                doc = document()
                doc['pages'][index]['events'][0][field] = float('nan')
                result = resolve_boundary_ties(doc)
                self.assertFalse(result['pages'][1]['events'][0]['tiedFromPrevious'])
