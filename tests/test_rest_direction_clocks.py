# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""The same rest column supplies written and performed direction boundaries."""
import copy
import unittest
from sheet_music_recognition.performance import perform_expressions
from sheet_music_recognition.printed_tempo_spans import resolve_pages, has_open
from sheet_music_recognition.musicxml import DIVISIONS
from test_expressive_performance import tempo_rest_document
from test_musicxml_detail import export
from test_printed_tempo_spans import document


def rest_case(kind, resolved=False):
    score = tempo_rest_document()
    mark = score['pages'][0]['score']['expressiveEvents'][0]
    pause = kind in ('BREATH', 'CAESURA')
    mark.update(qualifierText='', kind=kind)
    mark['evidence'][0].update(sourceId='printed-expression-symbol' if pause else 'printed-expression-word',
                               printedText=kind)
    if resolved:
        mark.update(scope='PART' if pause else 'SCORE',
                    start=dict(measureIndex=0, quarterBeatOffset=2.5 if pause else 2))
    return score


def linked():
    score = document()
    page = score['pages'][0]
    mark = page['score']['expressiveEvents'][0]
    mark.update(targetEventId='expression-rest-column:0:0:1:0', start=None)
    page['events'][0]['startBeat'] = 1
    page['score']['notes'][0]['positionInMeasure'] = .5
    page['score']['rests'] = [dict(measureIndex=0, staffIndex=0, staffCount=1,
                                   positionInMeasure=0, durationBeats=1)]
    return score


def performance(score):
    return perform_expressions(score, 120)['expressivePerformance'][0]['durationSeconds']


class RestDirectionClockTests(unittest.TestCase):
    def test_onset_and_release_roles_match_cached_anchors(self):
        for kind in ('RITARDANDO', 'ACCELERANDO', 'RITENUTO', 'RALLENTANDO', 'BREATH', 'CAESURA'):
            with self.subTest(kind=kind):
                score = rest_case(kind)
                before = copy.deepcopy(score)
                self.assertAlmostEqual(performance(rest_case(kind, True)), performance(score))
                expected = 2.5 if kind in ('BREATH', 'CAESURA') else 2
                self.assertEqual([int(DIVISIONS * expected)],
                                 [int(d.findtext('offset')) for d in export(*score['pages']).iter('direction')])
                self.assertEqual(before, score)

    def test_malformed_or_ambiguous_evidence_cannot_move_timing(self):
        for cause in ('text', 'staff', 'overflow', 'duplicate', 'wrong_duration'):
            with self.subTest(cause=cause):
                score = rest_case('BREATH')
                raw = score['pages'][0]['score']
                mark = raw['expressiveEvents'][0]
                if cause == 'text':
                    mark['evidence'][0]['sourceId'] = 'printed-expression-word'
                elif cause == 'staff':
                    mark['evidence'][0].update(staffIndex=1, staffCount=2)
                elif cause == 'overflow':
                    mark['targetEventId'] = 'expression-rest-column:0:0:1:5351931904'
                elif cause == 'duplicate':
                    raw['rests'].append(dict(raw['rests'][0]))
                else:
                    raw['rests'][0]['durationBeats'] = .25
                self.assertEqual(2., performance(score))

    def test_page_spanning_rest_tempo_requires_the_marked_rest(self):
        expected = perform_expressions(document(), 100)['expressivePerformance'][0]['durationSeconds']
        score = linked()
        self.assertAlmostEqual(expected, perform_expressions(score, 100)['expressivePerformance'][0]['durationSeconds'])
        self.assertEqual(2, len(export(*score['pages']).findall('.//dashes')))
        wrong_way = copy.deepcopy(score['pages'])
        wrong_way[1]['score']['tempoChanges'][0]['bpm'] = 80
        self.assertEqual(wrong_way, resolve_pages(wrong_way))
        score['pages'][0]['score']['rests'].clear()
        self.assertTrue(has_open(resolve_pages(score['pages'])[0]['score']['expressiveEvents'][0]))
