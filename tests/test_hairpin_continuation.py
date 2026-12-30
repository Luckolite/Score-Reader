# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""One authored source gesture divided at two printed page edges."""
import copy
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET

from sheet_music_recognition.dynamic_performance import _source_curves
from sheet_music_recognition.musicxml import write_musicxml
from test_dynamic_performance import fixture, level, messages, ramp


def split(sign):
    pages = []
    for i in range(3):
        mark = dict(ramp(sign, end=.9 if i == 2 else 1.), positionInMeasure=0. if i else .1)
        page = fixture(mark)['pages'][0]
        pages.append(page)
        page['sourcePage'] = i + 1
        score = page['score']
        score['firstMeasureNumber'] = i + 1
        for side in (('out',), ('in', 'out'), ('in',))[i]:
            source = 'printed-hairpin-edge:' + side
            bits = 0 if i else 1036831949
            score['expressiveEvents'].append(dict(
                eventId=f'{source}:lexical-dynamic:0:{bits}:0:1:{sign}',
                kind='CRESCENDO' if sign > 0 else 'DIMINUENDO', scope='UNRESOLVED',
                staffIndex=0, staffCount=1, qualifierText='1.0',
                evidence=[dict(sourceId=source, staffIndex=0, staffCount=1, pageIndex=0,
                               visualX=.1 if side == 'in' else .9, printedText='')]))
    return dict(pages=pages)


class HairpinContinuationTest(unittest.TestCase):
    def wedges(self, doc):
        before = copy.deepcopy(doc)
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp) / 'split.musicxml'
            write_musicxml(doc, out)
            root = ET.parse(out)
        self.assertEqual(before, doc)
        return [(bar, w.get('type')) for bar, m in enumerate(root.findall('.//measure'))
                for w in m.findall('.//wedge')]

    def test_original_clock_and_final_level_on_every_visit(self):
        for sign in (-1, 1):
            doc = split(sign)
            first, middle, last = doc['pages']
            last['score']['dynamicChanges'].append(level(3*sign, .9))
            first['score']['playbackDirections'] = [dict(measureBoundary=0, kind=4)]
            last['score']['playbackDirections'] = [dict(measureBoundary=1, kind=5)]
            self.assertEqual([(0., 10., 0., 3*sign), (10., 10., 3*sign, 3*sign)],
                             _source_curves(doc['pages'])[1, 0])
            self.assertEqual([(0, 'crescendo' if sign > 0 else 'diminuendo'), (2, 'stop')],
                             self.wedges(doc))
            joined = fixture(dict(ramp(sign), endMeasureIndex=2),
                             dict(level(3*sign, .9), measureIndex=2))
            page = joined['pages'][0]
            page.update(measureBeats=[4]*3, totalBeats=12)
            page['score']['playbackDirections'] = [dict(measureBoundary=0, kind=4),
                                                  dict(measureBoundary=3, kind=5)]
            for i, part in enumerate((middle, last), 1):
                page['score']['notes'].extend(dict(n, measureIndex=i) for n in part['score']['notes'])
                for e in part['events']:
                    page['events'].append(dict(e, measureIndex=i, sourceNoteIndex=len(page['events']),
                                               startBeat=e['startBeat']+i*4))
            self.assertEqual(messages(joined), messages(doc))

    def test_each_seam_needs_fresh_compatible_evidence(self):
        for issue in ('gap', 'restart', 'duplicate', 'aperture', 'level', 'missing', 'staff'):
            with self.subTest(issue=issue):
                doc = split(1)
                last = doc['pages'][-1]
                score = last['score']
                edges = score['expressiveEvents']
                if issue == 'gap':
                    last['sourcePage'] += 1
                elif issue == 'restart':
                    score['firstMeasureNumber'] = 1
                elif issue == 'duplicate':
                    edges.append(copy.deepcopy(edges[0]))
                elif issue == 'aperture':
                    edges[0]['qualifierText'] = '1.6'
                elif issue == 'level':
                    score['dynamicChanges'].append(level(-3, 0.))
                elif issue == 'missing':
                    edges.clear()
                else:
                    edges[0]['evidence'][0]['staffIndex'] = 1
                self.assertEqual([(0, 'crescendo'), (1, 'stop'), (2, 'crescendo'), (2, 'stop')],
                                 self.wedges(doc))
                self.assertEqual((0., 8., 0., 6.), _source_curves(doc['pages'])[1, 0][0])

    def test_open_word_reaches_same_owner_level_without_drawing_a_wedge(self):
        for issue in ('none', 'gap', 'wrong-hand', 'restart', 'private'):
            with self.subTest(issue=issue):
                doc = split(1)
                first, middle, last = doc['pages']
                for page in (middle, last):
                    page['score'].update(expressiveEvents=[], dynamicChanges=[])
                middle['sourcePage'] = 5 if issue == 'gap' else 2
                if issue == 'restart':
                    middle['score']['firstMeasureNumber'] = 1
                first['score']['expressiveEvents'] = [dict(
                    eventId='lexical-dynamic:0:1036831949:0:2:1', kind='CRESCENDO',
                    scope='UNRESOLVED', staffIndex=0, staffCount=2, qualifierText='cresc.',
                    evidence=[dict(sourceId='dynamic-word-ocr', staffIndex=0, staffCount=2,
                                   pageIndex=0, visualX=.1, printedText='cresc.')])]
                for page in doc['pages']:
                    score = page['score']
                    score['notes'] = [dict(n, staffIndex=i, staffCount=2)
                                      for n in score['notes'] for i in range(2)]
                    page['events'] = [dict(e, staffIndex=i, staffCount=2, midi=e['midi']-12*i,
                                           sourceNoteIndex=2*e['sourceNoteIndex']+i)
                                      for e in page['events'] for i in range(2)]
                shared = issue != 'wrong-hand'
                first['score']['dynamicChanges'][0].update(staffCount=2, sharedStaffs=shared)
                last['score']['dynamicChanges'] = [level(3, .9, 0 if shared else 1, 2,
                                                         sharedStaffs=shared)]
                if issue == 'private':
                    middle['score']['dynamicChanges'].append(level(-3, .1, 1, 2))
                self.assertEqual([], self.wedges(doc))
                curve = _source_curves(doc['pages'])[2, 0][0]
                self.assertEqual((0., 10., 0., 3) if issue == 'none' else (0., 4., 0., 6), curve)


class AccompanimentContinuationTest(unittest.TestCase):
    @staticmethod
    def source(counts):
        from test_mixed_staff_layout import multipage
        from sheet_music_recognition import staff_layout
        doc = multipage()
        templates = doc['pages'][:2]
        pages = copy.deepcopy(templates)
        doc['pages'] = pages
        for i, (page, count) in enumerate(zip(pages, counts)):
            template = templates[count - 2]
            page.update(measureBeats=[4], totalBeats=4,
                        events=[dict(e, durationFallback=False, tiedFromPrevious=False)
                                for e in template['events'] if e['measureIndex'] == 0])
            score = page['score']
            score.update(notes=[dict(n, positionInMeasure=(.1, .5, .9)[j % 3])
                                for j, n in enumerate(template['score']['notes']) if n['measureIndex'] == 0],
                         measures=template['score']['measures'][:1])
            bounds = [score['measures'][0][k] for k in ('left', 'right', 'top', 'bottom')]
            page['printedSystemBraces'] = [dict(firstMeasureIndex=0, measureCount=1,
                staffCount=count, openingBounds=bounds, closingBounds=list(bounds))]
            sample = split(1)['pages'][2*i]['score']
            for key in ('dynamicChanges', 'expressiveEvents'):
                score[key] = sample[key]
            event = score['expressiveEvents'][0]
            for row in [event, event['evidence'][0], score['dynamicChanges'][0]]:
                row.update(staffIndex=count-2, staffCount=count)
            event['eventId'] = event['eventId'].rsplit(':', 3)[0] + f':{count-2}:{count}:1'
        return staff_layout.retain(doc)

    def test_proved_hand_keeps_one_gain_and_one_written_gesture(self):
        from test_mixed_staff_layout import MixedStaffLayoutTests
        from sheet_music_recognition import staff_layout, hairpin_continuation
        for counts in ((2, 3), (3, 2)):
            doc = self.source(counts)
            pages = doc['pages']
            self.assertEqual({0, 1}, staff_layout.accompaniment_pages(doc))
            self.assertEqual({}, hairpin_continuation.links(pages))
            self.assertEqual({(3, 1): [(0., 6., 0., 6.)]}, _source_curves(pages, (True, True)))
            voice, piano = MixedStaffLayoutTests().render(doc).findall('part')
            self.assertFalse(voice.findall('.//wedge'))
            self.assertEqual(['crescendo', 'stop'], [w.get('type') for w in piano.findall('.//wedge')])
            for page in pages:
                page['score']['dynamicChanges'][0]['sharedStaffs'] = True
            self.assertEqual({}, hairpin_continuation.links(pages, (True, True)))

    def test_stale_level_cannot_reach_a_future_voice(self):
        pages = self.source((2, 3))['pages']
        for page in pages:
            page['score']['dynamicChanges'] = []
        pages[0]['score']['dynamicChanges'] = [level(-12, count=3)]
        self.assertEqual({}, _source_curves(pages, (True, True)))
        pages[0]['score']['dynamicChanges'] = [level(-12, count=2)]
        self.assertEqual({(3, 1): [(0., 0., -12, -12)]}, _source_curves(pages, (True, True)))

    def test_word_arrival_stays_with_the_same_hand(self):
        for count in (2, 3):
            pages = self.source((count, 5-count))['pages']
            first, last = [p['score'] for p in pages]
            event = first['expressiveEvents'][0]
            event.update(eventId=event['eventId'].removeprefix('printed-hairpin-edge:out:'),
                         qualifierText='cresc.')
            event['evidence'][0].update(sourceId='dynamic-word-ocr', printedText='cresc.')
            last['expressiveEvents'] = []
            last['dynamicChanges'] = [level(3, .9, 3-count, 5-count)]
            self.assertEqual((0., 6., 0., 3), _source_curves(pages, (True, True))[3, 1][0])
            last['dynamicChanges'][0]['staffIndex'] += 1
            self.assertEqual((0., 4., 0., 6.), _source_curves(pages, (True, True))[3, 1][0])
