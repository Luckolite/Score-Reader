# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Original synthetic page boundaries, without source score material."""
import copy
import math
import tempfile
import unittest
from pathlib import Path
import xml.etree.ElementTree as ET
from sheet_music_recognition.printed_tempo_spans import OPEN, resolve_pages, has_open
from sheet_music_recognition.performance import perform_expressions
from sheet_music_recognition.musicxml import write_musicxml


def document():
    def proof(source):
        return dict(sourceId=source, pageIndex=0, visualX=0, staffIndex=0,
                    staffCount=1, printedText='faster')
    event = dict(eventId='faster', kind='UNRESOLVED_DIRECTION',
                 start=dict(measureIndex=0, quarterBeatOffset=0), end=None,
                 scope='UNRESOLVED', staffIndex=0, staffCount=1,
                 targetEventId='expression-column:0:0:1:0', strength='UNSPECIFIED',
                 qualifierText='', evidence=[proof('printed-expression-word'), proof(OPEN+'2')])
    def page(number, bpm, expressions):
        return dict(events=[dict(midi=60, startBeat=0, durationBeats=1,
                                 staffIndex=0, staffCount=1, tiedFromPrevious=False)],
                    measureBeats=[4, 4], totalBeats=8,
                    score=dict(firstMeasureNumber=number,
                               notes=[dict(measureIndex=0, positionInMeasure=0,
                                           staffIndex=0, staffCount=1)],
                               tempoChanges=[dict(measureIndex=0, positionInMeasure=0, bpm=bpm)],
                               expressiveEvents=expressions))
    return dict(pages=[page(1, 100, [event]), page(3, 150, [])])


class PrintedTempoSpanTests(unittest.TestCase):
    def test_document_clock_reaches_written_target_without_mutation(self):
        doc = document()
        before = copy.deepcopy(doc)
        performed = perform_expressions(doc, 100)
        expected = 60*8/50*math.log(1.5) + 60*8/150
        self.assertAlmostEqual(expected, performed['expressivePerformance'][0]['durationSeconds'])
        self.assertEqual(before, doc)

    def test_export_shares_unmodified_pages_and_preserves_the_input(self):
        doc = document()
        before = copy.deepcopy(doc)
        resolved = resolve_pages(doc['pages'], copy_input=False)
        self.assertEqual(resolve_pages(doc['pages']), resolved)
        self.assertIs(resolved[1], doc['pages'][1])
        self.assertEqual('ACCELERANDO', resolved[0]['score']['expressiveEvents'][0]['kind'])
        with tempfile.TemporaryDirectory() as folder:
            write_musicxml(doc, Path(folder) / 'voice.musicxml')
        self.assertEqual(before, doc)

    def test_excluded_endpoint_does_not_invent_acceleration(self):
        doc = document()
        doc['pages'] = doc['pages'][:1]
        performed = perform_expressions(doc, 100)
        self.assertAlmostEqual(4.8, performed['expressivePerformance'][0]['durationSeconds'])
        self.assertTrue(has_open(resolve_pages(doc['pages'])[0]['score']['expressiveEvents'][0]))

    def test_omitted_physical_page_keeps_tempo_span_open_and_omits_xml_dashes(self):
        doc = document()
        doc['pages'][0]['sourcePage'] = 0
        doc['pages'][1]['sourcePage'] = 2
        performed = perform_expressions(doc, 100)
        self.assertAlmostEqual(8, performed['expressivePerformance'][0]['durationSeconds'])
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder)/'synthetic.musicxml'
            write_musicxml(doc, path)
            self.assertEqual([], ET.parse(path).findall('.//dashes'))

    def test_conflicting_current_mark_is_not_order_dependent(self):
        for values in ((100, 110), (110, 100)):
            doc = document()
            doc['pages'][0]['score']['tempoChanges'] = [
                dict(measureIndex=0, positionInMeasure=0, bpm=bpm) for bpm in values]
            event = resolve_pages(doc['pages'])[0]['score']['expressiveEvents'][0]
            self.assertEqual('UNRESOLVED_DIRECTION', event['kind'])

    def test_xml_dashes_end_on_next_page_opening(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder)/'synthetic.musicxml'
            write_musicxml(document(), path)
            root = ET.parse(path).getroot()
        found = []
        for measure in root.findall('part/measure'):
            for direction in measure.findall('direction'):
                dash = direction.find('direction-type/dashes')
                if dash is not None:
                    found.append((measure.attrib['number'], dash.attrib['type'],
                                  dash.attrib['number'], direction.findtext('offset')))
        self.assertEqual([('1', 'start', '1', '0'), ('3', 'stop', '1', '0')], found)

    def test_restart_cannot_complete_a_tempo_span_from_another_arrangement(self):
        for first, pickup in ((0, False), (0, True), (1, True)):
            doc = document()
            left, right = doc['pages']
            left['score'].update(firstMeasureNumber=first, openingPickup=pickup)
            beats = 1 if pickup else 4
            left.update(measureBeats=[beats], totalBeats=beats)
            left['score']['expressiveEvents'][0]['evidence'][1]['sourceId'] = OPEN + '1'
            right['score']['firstMeasureNumber'] = 1
            self.assertTrue(has_open(resolve_pages(doc['pages'])[0]['score']['expressiveEvents'][0]))
            with tempfile.TemporaryDirectory() as folder:
                path = Path(folder) / 'restart.musicxml'
                write_musicxml(doc, path)
                self.assertEqual([], ET.parse(path).findall('.//dashes'))

    def test_pickup_ordinal_controls_written_and_performed_arrival(self):
        for first in (0, 1):
            doc = document()
            left, right = doc['pages']
            left.update(measureBeats=[1, 4], totalBeats=5)
            left['score'].update(openingPickup=True, firstMeasureNumber=first)
            right['score']['firstMeasureNumber'] = 2
            performed = perform_expressions(doc, 100)
            expected = 60 * 5 / 50 * math.log(1.5) + 60 * 8 / 150
            self.assertAlmostEqual(expected, performed['expressivePerformance'][0]['durationSeconds'])
            with tempfile.TemporaryDirectory() as folder:
                path = Path(folder) / 'pickup.musicxml'
                write_musicxml(doc, path)
                bars = ET.parse(path).findall('part/measure')
            self.assertEqual(['0', '1', '2', '3'], [bar.get('number') for bar in bars])
            self.assertIsNotNone(bars[2].find('.//dashes[@type="stop"]'))
            right['score']['firstMeasureNumber'] = 3
            event = resolve_pages(doc['pages'])[0]['score']['expressiveEvents'][0]
            self.assertIsNone(event['end'])

    def test_tempo_endpoint_counts_written_bars_not_system_fragments(self):
        left, right = document()['pages']
        left.update(measureBeats=[2, 2], totalBeats=4, printedMeasureContinuations=[1])
        left['score'].update(firstMeasureNumber=12, measures=[{'bottom': .4}, {'top': .5}])
        right['score']['firstMeasureNumber'] = 13
        event = resolve_pages([left, right])[0]['score']['expressiveEvents'][0]
        self.assertEqual(2, event['end']['measureIndex'])
        right['score']['firstMeasureNumber'] = 14
        self.assertIsNone(resolve_pages([left, right])[0]['score']['expressiveEvents'][0]['end'])
