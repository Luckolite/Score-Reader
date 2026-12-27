# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Exercise page offsets through the written and performed clocks."""
import copy
import json
import tempfile
import unittest
from pathlib import Path
import xml.etree.ElementTree as ET

from sheet_music_recognition.midi import performance_events, performed_document
from sheet_music_recognition.musicxml import DIVISIONS, write_musicxml


def page(length, *attacks):
    notes, events = [], []
    for index, (start, duration) in enumerate(attacks):
        notes.append(dict(measureIndex=0, staffIndex=0, staffCount=1, positionInMeasure=start/length))
        events.append(dict(measureIndex=0, staffIndex=0, staffCount=1, sourceNoteIndex=index,
                           durationFallback=False, startBeat=start, durationBeats=duration,
                           midi=65+index, tiedFromPrevious=False))
    return dict(measureBeats=[length], totalBeats=length, events=events,
                score=dict(notes=notes, tempoChanges=[]))


def attacks(document):
    ppq, events, end = performance_events(document)
    return [tick/ppq for tick, _, msg in events if msg[0] & 240 == 144 and msg[2] > 0]


class TerminalPageClockTests(unittest.TestCase):
    def test_estimate_cannot_extend_a_page_or_ring_over_the_next_attack(self):
        for length in (1, 2, 4):
            with self.subTest(length=length), tempfile.TemporaryDirectory() as folder:
                first = page(length, (length - .25, .5))
                first['events'][0]['durationFallback'] = True
                following = page(1, (0, 1))
                following['events'][0]['midi'] = 72
                doc = dict(pages=[first, following])
                before = json.dumps(doc).encode()
                path = Path(folder)/'estimate.musicxml'
                write_musicxml(doc, path)
                bar = ET.parse(path).find('part/measure')
                self.assertEqual(length * DIVISIONS, sum(int(n.findtext('duration')) for n in bar.findall('note')))
                ppq, events, _ = performance_events(doc)
                self.assertEqual([length * ppq], [t for t, _, m in events if m[0] & 240 == 128 and m[1] == 65])
                self.assertEqual([length * ppq], [t for t, _, m in events if m[0] & 240 == 144 and m[1] == 72])
                self.assertEqual(before, json.dumps(doc).encode())

    def test_unrelated_estimate_preserves_a_real_cross_page_tie(self):
        from test_boundary_ties import document
        doc = document()
        first = doc['pages'][0]
        tail = page(4, (3.75, .5))
        first['events'].append(dict(tail['events'][0], durationFallback=True, sourceNoteIndex=1))
        first['score']['notes'].append(tail['score']['notes'][0])
        before = json.dumps(doc).encode()
        ppq, events, end = performance_events(doc)
        self.assertEqual(8 * ppq, end)
        self.assertEqual([0], [t for t, _, m in events if m[0] & 240 == 144 and m[1] == 60])
        self.assertEqual([8 * ppq], [t for t, _, m in events if m[0] & 240 == 128 and m[1] == 60])
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder)/'tie.musicxml'
            write_musicxml(doc, path)
            self.assertEqual(['start', 'stop'], [t.get('type') for t in ET.parse(path).findall('.//tie')])
        self.assertEqual(before, json.dumps(doc).encode())

    def test_estimated_unison_cannot_acquire_or_break_a_page_tie(self):
        from sheet_music_recognition.page_extent import bound_estimated_releases
        from test_boundary_ties import document
        for legacy in (True, False):
            with self.subTest(legacy=legacy):
                tail = page(4, (3.75, .5))
                tail['events'][0]['durationFallback'] = True
                if legacy:
                    next_page = page(1, (0, 1))
                    next_page['events'][0]['tiedFromPrevious'] = True
                    doc = dict(pages=[tail, next_page])
                else:
                    doc = document()
                    first = doc['pages'][0]
                    first['events'].append(dict(tail['events'][0], midi=60, sourceNoteIndex=1))
                    first['score']['notes'].extend(tail['score']['notes'])
                before = json.dumps(doc).encode()
                self.assertIs(doc, bound_estimated_releases(doc))
                self.assertEqual([3.75, 4] if legacy else [0, 3.75], attacks(doc))
                self.assertEqual(before, json.dumps(doc).encode())

    def test_mixed_or_disputed_estimates_cannot_be_rewritten(self):
        from sheet_music_recognition.page_extent import bound_estimated_releases
        for edits in (dict(sourceNoteIndex=True), dict(sourceNoteIndex=1),
                      dict(boundaryTies=8), dict(tiedFromPrevious=True), dict(grace=True)):
            first = page(2, (1.75, .5))
            first['events'][0].update(edits, durationFallback=True)
            doc = dict(pages=[first])
            self.assertIs(doc, bound_estimated_releases(doc))
        mixed = page(2, (1.5, 1), (1.75, .5))
        mixed['events'][1]['durationFallback'] = True
        doc = dict(pages=[mixed])
        self.assertIs(doc, bound_estimated_releases(doc))

    def test_source_owned_release_preserves_page_two_offset(self):
        doc = dict(pages=[page(3, (2.5, .5), (3, .25)), page(4, (0, 1))])
        before = copy.deepcopy(doc)
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder)/'page.musicxml'
            write_musicxml(doc, path)
            bar = ET.parse(path).getroot().find('part/measure')
        extent = sum(int(n.findtext('duration')) for n in bar.findall('note')) / DIVISIONS
        self.assertEqual(3.25, extent)
        self.assertEqual([2.5, 3, extent], attacks(doc))
        self.assertEqual(before, doc)

    def test_maximum_release_in_terminal_measure_wins_once(self):
        first = page(4, (3.25, 1), (3.625, 1))
        first.update(measureBeats=[1, 3], totalBeats=4)
        for row in first['score']['notes'] + first['events']:
            row['measureIndex'] = 1
        doc = dict(pages=[first, page(4, (0, 1))])
        adjusted = performed_document(doc)[0]
        self.assertEqual([1, 3.625], adjusted['pages'][0]['measureBeats'])
        self.assertEqual(4.625, adjusted['pages'][0]['totalBeats'])
        self.assertEqual(first['events'], adjusted['pages'][0]['events'])
        self.assertEqual([3.25, 3.625, 4.625], attacks(doc))

    def test_pickup_and_cross_bar_tie_keep_the_original_clock(self):
        first = page(1, (0, 1))
        first['score']['openingPickup'] = True
        second = page(4, (0, 2))
        second['events'][0]['tiedFromPrevious'] = True
        self.assertEqual([0], attacks(dict(pages=[first, second])))

    def test_unproved_or_performance_only_overruns_cannot_retime_a_page(self):
        for edits in [dict(sourceNoteIndex=7), dict(sourceNoteIndex=True),
                      dict(measureIndex=1), dict(durationFallback=True), dict(grace=True),
                      dict(staffIndex=1), dict(durationBeats=129),
                      dict(writtenPlacement=dict(onsetBeats=3.5, durationBeats=.25))]:
            with self.subTest(edits=edits):
                first = page(4, (3.75, .5))
                first['events'][0].update(edits)
                doc = dict(pages=[first, page(4, (0, 1))])
                self.assertEqual(4, performed_document(doc)[0]['pages'][0]['totalBeats'])

    def test_unowned_sustain_does_not_extend_otherwise_valid_page(self):
        first = page(4, (3.5, 1), (3.75, 1))
        del first['events'][1]['sourceNoteIndex']
        doc = dict(pages=[first, page(4, (0, 1))])
        self.assertEqual(4, performed_document(doc)[0]['pages'][0]['totalBeats'])

    def test_rounding_noise_keeps_original_extent(self):
        first = page(3, (2.5, .50001))
        doc = dict(pages=[first, page(4, (0, 1))])
        self.assertEqual(3, performed_document(doc)[0]['pages'][0]['totalBeats'])
