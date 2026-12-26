# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
import unittest

from sheet_music_recognition.midi import performed_document
from sheet_music_recognition.rhythmic_feel import realize
from test_rhythmic_feel import _command, _score
from test_slide_identity_original import original


class SwingOwnershipTest(unittest.TestCase):
    def test_conflicting_source_cannot_complete_a_pair(self):
        for issue in ('duplicate', 'stale', 'fallback', 'count', 'boolean', 'missing', 'grace'):
            with self.subTest(issue=issue):
                doc = _score([_command(0, 'swing', 'Rock Swing')])
                page = doc['pages'][0]
                source = page['score']['notes'][0]
                lead, offbeat = page['events'][:2]
                if issue == 'duplicate':
                    offbeat['sourceNoteIndex'] = 0
                elif issue == 'stale':
                    source['staffCount'] = 2
                elif issue == 'fallback':
                    lead['durationFallback'] = True
                elif issue == 'count':
                    lead['staffCount'] = source['staffCount'] = 2
                elif issue == 'boolean':
                    offbeat['sourceNoteIndex'] = False
                elif issue == 'missing':
                    del offbeat['measureIndex']
                else:
                    source['articulations'] = 32768
                before = copy.deepcopy(doc)
                result = realize(doc)['pages'][0]['events']
                self.assertEqual(.5, result[0]['durationBeats'])
                self.assertEqual(.5, result[1]['startBeat'])
                self.assertAlmostEqual(1 + 2/3, result[3]['startBeat'])
                self.assertEqual(before, doc)

    def test_connected_slide_keeps_the_exact_target_column(self):
        doc = original()
        page = doc['pages'][0]
        page.update(measureBeats=[1], totalBeats=1)
        page['score'].update(tempoChanges=[], expressiveEvents=[_command(0, 'swing', 'Rock Swing')])
        for i, event in enumerate(page['events']):
            event.update(durationBeats=.5, startBeat=.5*i, sourceNoteIndex=i)
        sounding, _, _ = performed_document(doc)
        source, target = sounding['pages'][0]['events']
        self.assertEqual(.5, source['durationBeats'])
        self.assertEqual(.5, target['startBeat'])
        self.assertEqual(60, target['_continuousSlide']['sourceMidi'])

    def test_spoken_feel_carries_only_across_adjacent_pages(self):
        for physical, expected in ((2, 2/3), (3, .5)):
            doc = _score([_command(0, 'swing', 'Rock Swing')])
            doc['pages'][0]['sourcePage'] = 1
            doc['pages'].append(dict(_score([])['pages'][0], sourcePage=physical))
            self.assertAlmostEqual(expected, realize(doc)['pages'][1]['events'][1]['startBeat'])
