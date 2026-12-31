# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""One technical plus belongs to one printed attack."""
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET

from sheet_music_recognition._printed_note_marks import target
from sheet_music_recognition.musicxml import write_musicxml


def document():
    notes, events = [], []
    for i, (step, midi, beat) in enumerate(((0, 60, 0), (2, 64, 0), (2, 64, 2))):
        notes.append(dict(measureIndex=0, positionInMeasure=.2 + .25 * beat, pageY=.4 - step * .02,
                          staffStep=step, staffIndex=0, staffCount=1))
        events.append(dict(measureIndex=0, staffIndex=0, staffCount=1, sourceNoteIndex=i,
                           startBeat=beat, durationBeats=2, midi=midi, durationFallback=False,
                           tiedFromPrevious=False))
    evidence = dict(sourceId='printed-left-hand-pizzicato', printedText='+', pageIndex=0,
                    visualX=.2, staffIndex=0, staffCount=1)
    mark = dict(eventId='synthetic:plus', kind='UNRESOLVED_DIRECTION', scope='NOTE', staffIndex=0,
                staffCount=1, strength='UNSPECIFIED', qualifierText='left-hand-pizzicato',
                targetEventId=target(notes[1], 'left-hand-pizzicato-note-v1:'), evidence=[evidence],
                start=dict(measureIndex=0, quarterBeatOffset=0), end=None)
    score = dict(firstMeasureNumber=1, notes=notes, measures=[{}], tempoChanges=[], expressiveEvents=[mark])
    return dict(pages=[dict(events=events, measureBeats=[4], totalBeats=4, score=score)])


class PizzicatoExportTest(unittest.TestCase):
    def export(self, doc):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / 'test.musicxml'
            write_musicxml(doc, path)
            root = ET.parse(path)
        self.assertFalse(root.findall('.//words'))
        notes = [n for n in root.findall('.//note') if n.find('pitch') is not None]
        self.assertEqual(['C', 'E', 'E'], [n.findtext('pitch/step') for n in notes])
        return [[s.get('smufl') for s in n.findall('notations/technical/stopped')] for n in notes]

    def test_exact_member_only_before_and_after_clock_resolution(self):
        doc = document()
        wanted = [[], ['pluckedLeftHandPizzicato'], []]
        self.assertEqual(wanted, self.export(doc))
        doc['pages'][0]['score']['expressiveEvents'][0].update(scope='UNRESOLVED', start=None)
        self.assertEqual(wanted, self.export(doc))

    def test_reject_stale_ambiguous_and_foreign_owners(self):
        for fault in ('target', 'clock', 'evidence', 'duplicate'):
            doc = document()
            marks = doc['pages'][0]['score']['expressiveEvents']
            if fault == 'target':
                marks[0]['targetEventId'] += '0'
            elif fault == 'clock':
                marks[0]['start']['quarterBeatOffset'] = 2
            elif fault == 'evidence':
                marks[0]['evidence'][0]['printedText'] = 'x'
            else:
                marks.append(dict(marks[0], eventId='second'))
            self.assertEqual([[], [], []], self.export(doc), fault)
