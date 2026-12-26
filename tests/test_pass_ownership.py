# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""A second-pass instruction must never silence an unrelated first-pass attack."""
import copy
import struct
import unittest
from sheet_music_recognition.navigation import _second_only_owners, project_navigation
from sheet_music_recognition.midi import performed_document
from test_auxiliary_pass import source_page
from test_expressive_performance import expression
from test_unpitched_consumers import unpitched, repeat


def sample():
    page = source_page(0, 0, 4)
    page['score']['playbackDirections'] = repeat()
    page['score']['expressiveEvents'] = page['score']['expressiveEvents'][:1]
    return page


def pair():
    page = sample()
    source = 'printed-second-pass-only:v1'
    mark = page['score']['expressiveEvents'][0]
    mark.update(eventId=source + ':0:0', scope='UNRESOLVED')
    mark['evidence'][0]['sourceId'] = source
    positions = (.125, .625)
    mark['targetEventId'] = ','.join(str(struct.unpack('>i', struct.pack('>f', v))[0]) for v in positions)
    for i, position in enumerate(positions):
        page['score']['notes'][i].update(staffIndex=0, positionInMeasure=position)
        page['events'][i].update(staffIndex=0, startBeat=2 * i)
    return page


class PassOwnershipTest(unittest.TestCase):
    def test_auxiliary_source_index_cannot_mute_another_staff(self):
        page = sample()
        page['events'][0].update(staffIndex=2)
        self.assertFalse(_second_only_owners(page))
        played = project_navigation(dict(pages=[page]))
        self.assertEqual(6, len(played['pages'][0]['events']))

    def test_ambiguous_source_owner_is_not_silenced(self):
        page = sample()
        page['events'][1]['sourceNoteIndex'] = 0
        self.assertFalse(_second_only_owners(page))

    def test_parenthesized_pair_requires_all_owners_and_matching_evidence(self):
        self.assertEqual({0, 1}, _second_only_owners(pair()))
        for change in (dict(staffIndex=1), dict(staffCount=2), dict(measureIndex=1),
                       dict(sourceNoteIndex=False), dict(startBeat=4)):
            with self.subTest(change=change):
                page = pair()
                page['events'][0].update(change)
                self.assertFalse(_second_only_owners(page))
        page = pair()
        page['score']['expressiveEvents'][0]['evidence'][0]['staffIndex'] = 1
        self.assertFalse(_second_only_owners(page))

    def test_stale_visit_tag_is_not_proof(self):
        for expressive in (False, True):
            page = sample()
            page['score']['expressiveEvents'] = []
            page['events'][1]['_secondOnlyBar'] = 0
            if expressive:
                mark = expression('TEMPO_MARKING')
                mark['qualifierText'] = 'adagio'
                mark['evidence'][0]['printedText'] = 'Adagio'
                page['score']['expressiveEvents'].append(mark)
            played, _, _ = performed_document(dict(pages=[page]))
            self.assertEqual(6, len(played['pages'][0]['events']))

    def test_unpitched_auxiliary_uses_same_pass_on_both_clocks(self):
        for expressive in (False, True):
            with self.subTest(expressive=expressive):
                page = sample()
                page['score']['notes'][0].update(kind='UNPITCHED')
                page['events'][0] = dict(unpitched(), staffCount=3, sourceNoteIndex=0, measureIndex=0)
                if expressive:
                    mark = expression('TEMPO_MARKING')
                    mark['qualifierText'] = 'adagio'
                    mark['evidence'][0]['printedText'] = 'Adagio'
                    page['score']['expressiveEvents'].append(mark)
                original = copy.deepcopy(page)
                played, _, _ = performed_document(dict(pages=[page]))
                self.assertEqual(original, page)
                events = played['pages'][0]['events']
                self.assertEqual(1, sum(n.get('kind') == 'UNPITCHED' for n in events))
                self.assertEqual(5, len(events))
