# Copyright 2026 Music Sheets contributors. SPDX-License-Identifier: Apache-2.0
"""Original decoded events through the real Java bridges and MIDI writer."""
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
from sheet_music_recognition.midi import write_midi
from test_navigation_midi import document, direction, note, note_intervals


def unresolved(expressive=False):
    page=dict(measureBeats=[4,4],totalBeats=8,events=[dict(startBeat=0,midi=60,durationBeats=1,staffIndex=0,staffCount=1),dict(startBeat=4,midi=62,durationBeats=1,staffIndex=0,staffCount=1)],score=dict(playbackDirections=[dict(measureBoundary=1,kind=13)]))
    if expressive:
        page['score']['expressiveEvents']=[dict(eventId='rit',kind='RITARDANDO',start=dict(measureIndex=0,quarterBeatOffset=0),end=dict(measureIndex=1,quarterBeatOffset=0),scope='SCORE',staffIndex=0,staffCount=1,targetEventId=None,strength='UNSPECIFIED',qualifierText='',evidence=[dict(sourceId='original-synthetic',pageIndex=0,visualX=.1,staffIndex=0,staffCount=1,printedText='rit.')])]
    return dict(pages=[page])


class NavigationAdmissionTest(unittest.TestCase):
    def test_opening_evidence_reaches_shared_arrangement_bridge(self):
        from sheet_music_recognition.navigation import arrangement_ranges
        def page(count, start, staves, top, opening, source):
            return dict(sourcePage=source, measureBeats=[4]*count, score=dict(
                firstMeasureNumber=start, measures=[dict(top=top)]*count,
                notes=[dict(staffCount=staves)],
                tempoChanges=[dict(measureIndex=0, positionInMeasure=0,
                                   bpm=96, beatUnit=1)] if opening else [],
                meterChanges=[dict(measureIndex=0, numerator=4,
                                   denominator=4)] if opening else []))
        pages = [page(20,1,1,.12,True,0), page(18,21,1,.08,False,1),
                 page(19,1,1,.12,True,2), page(20,20,1,.08,False,3),
                 page(8,0,4,.15,True,4), page(12,0,4,.08,False,5)]
        self.assertEqual(arrangement_ranges(pages), [
            dict(firstPage=0,pageAfterLast=2), dict(firstPage=2,pageAfterLast=4),
            dict(firstPage=4,pageAfterLast=6)])
        pages[5]['sourcePage'] = 6
        self.assertEqual(arrangement_ranges(pages), [
            dict(firstPage=0,pageAfterLast=2), dict(firstPage=2,pageAfterLast=6)])

    def refuses_before_output(self, document):
        with tempfile.TemporaryDirectory() as folder:
            target=Path(folder)/'unresolved.mid'
            with self.assertRaises(ValueError):
                write_midi(document,target)
            self.assertFalse(target.exists())

    def test_actual_ordinary_bridge_refuses_unexpanded_measure_repeat(self):
        self.refuses_before_output(unresolved())

    def test_actual_expressive_bridge_refuses_unexpanded_measure_repeat(self):
        self.refuses_before_output(unresolved(True))

    def test_jump_cannot_acquire_a_different_page_by_offset(self):
        import copy

        for expressive in (False, True):
            for owner, at, beat, valid in ((0, 3, 0, False), (1, -1, 0, False),
                                           (0, 2, 1, False), (0, True, 0, False),
                                           (0, 2, 0, True), (0, 1, 4, True)):
                with self.subTest(expressive=expressive, owner=owner, at=at, beat=beat):
                    pages = [document([4, 4], [note(0, p, 1), note(4, p+1, 1)], [])['pages'][0]
                             for p in (60, 64)]
                    for i, page in enumerate(pages):
                        page['sourcePage'] = i + 1
                    mark = direction(at, 7)
                    if beat:
                        mark['details'] = dict(eventId='printed-return', quarterBeatOffset=beat,
                                               printedText='D.C.')
                    pages[owner]['score']['playbackDirections'] = [mark]
                    if expressive:
                        pages[0]['score']['expressiveEvents'] = unresolved(True)['pages'][0]['score']['expressiveEvents']
                    doc = dict(pages=pages)
                    before = copy.deepcopy(doc)
                    with tempfile.TemporaryDirectory() as folder:
                        path = Path(folder) / 'visit.mid'
                        if valid:
                            write_midi(doc, path)
                            self.assertEqual([60, 61, 60, 61, 64, 65],
                                             [p for p, _, _ in note_intervals(path.read_bytes())])
                        else:
                            with self.assertRaisesRegex(ValueError, 'semantic integer|outside page'):
                                write_midi(doc, path)
                            self.assertFalse(path.exists())
                    self.assertEqual(before, doc)

    def test_only_the_retained_side_of_a_gap_can_supply_a_jump(self):
        import copy

        for expressive in (False, True):
            for case in ('adjacent', 'lost', 'full', 'owned', 'duplicate', 'unused', 'command'):
                with self.subTest(expressive=expressive, case=case):
                    pages = [document([4, 4], [note(0, p), note(4, p + 1)], [])['pages'][0]
                             for p in (60, 64)]
                    pages[0]['sourcePage'] = 1
                    pages[1]['sourcePage'] = 2 if case == 'adjacent' else 3
                    left, right = [p['score']['playbackDirections'] for p in pages]
                    if case == 'command':
                        right.append(direction(0, 7))
                    else:
                        if case != 'unused':
                            right.append(direction(2, 8))
                        if case != 'owned':
                            left.append(dict(direction(1 if case == 'full' else 2, 0),
                                             details=dict(eventId='sign', printedText='Segno',
                                                          quarterBeatOffset=4 if case == 'full' else 0)))
                        if case in ('owned', 'duplicate'):
                            right.append(dict(direction(0, 0), details=dict(eventId='sign', printedText='Segno')))
                    if expressive:
                        pages[0]['score']['expressiveEvents'] = unresolved(True)['pages'][0]['score']['expressiveEvents']
                    doc = dict(pages=pages)
                    before = copy.deepcopy(doc)
                    with tempfile.TemporaryDirectory() as folder:
                        path = Path(folder) / 'partial.mid'
                        if case in ('lost', 'full', 'command'):
                            with self.assertRaisesRegex(ValueError, 'omitted score pages'):
                                write_midi(doc, path)
                            self.assertFalse(path.exists())
                        else:
                            write_midi(doc, path)
                            expected = [60, 61, 64, 65] + ([] if case == 'unused' else [64, 65])
                            self.assertEqual(expected, [p for p, _, _ in note_intervals(path.read_bytes())])
                    self.assertEqual(before, doc)

    def test_partial_score_requires_retained_pages_between_repeat_edges(self):
        for expressive in (False, True):
            for later_page, local_repeat, expected in (
                (2, None, [60, 62, 60, 62]),
                (3, None, None),
                (3, 0, [60, 60, 62]),
                (3, 1, [60, 62, 62]),
            ):
                with self.subTest(expressive=expressive, later_page=later_page, local=local_repeat):
                    pages = [document([4], [note(0, pitch, 4)], [])['pages'][0]
                             for pitch in (60, 62)]
                    for page, physical in zip(pages, (1, later_page)):
                        page.update(sourcePage=physical)
                        page['score']['firstMeasureNumber'] = physical
                    if local_repeat is None:
                        pages[0]['score']['playbackDirections'] = [direction(0, 4)]
                        pages[1]['score']['playbackDirections'] = [direction(1, 5)]
                    else:
                        pages[local_repeat]['score']['playbackDirections'] = [direction(0, 4), direction(1, 5)]
                    if expressive:
                        pages[0]['score']['expressiveEvents'] = unresolved(True)['pages'][0]['score']['expressiveEvents']
                    with tempfile.TemporaryDirectory() as folder:
                        path = Path(folder) / 'selected-pages.mid'
                        if expected is None:
                            with self.assertRaisesRegex(ValueError, 'crosses omitted score pages'):
                                write_midi(dict(pages=pages), path)
                            self.assertFalse(path.exists())
                        else:
                            write_midi(dict(pages=pages), path)
                            self.assertEqual(expected, [pitch for pitch, _, _ in note_intervals(path.read_bytes())])

    def test_python_refuses_legacy_complete_route_with_diagnostics(self):
        # Protocol-value control for the retained old-bridge diagnostic defense.
        route=dict(complete=True,diagnostics=[dict(code='UNSUPPORTED_MEASURE_REPEAT')],occurrences=[])
        with patch('sheet_music_recognition.navigation._route',return_value=route):
            self.refuses_before_output(unresolved())
