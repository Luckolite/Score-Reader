# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""A shared head keeps its beam and one attack."""
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET

from sheet_music_recognition._printed_note_marks import target
from sheet_music_recognition.musicxml import write_musicxml


def document():
    notes, events = [], []
    for i, (step, midi, beat) in enumerate(((4, 71, 0), (3, 69, .5), (2, 67, 1))):
        notes.append(dict(measureIndex=0, positionInMeasure=.2 + .25 * beat, pageY=.4 - step * .02,
                          staffStep=step, stemDirection=-1, beamCount=1, staffIndex=0, staffCount=1))
        events.append(dict(measureIndex=0, staffIndex=0, staffCount=1, sourceNoteIndex=i,
                           startBeat=beat, durationBeats=.5, midi=midi, durationFallback=False,
                           tiedFromPrevious=False))
    evidence = dict(sourceId='printed-opposed-stem', printedText='flag', pageIndex=0,
                    visualX=.2, staffIndex=0, staffCount=1)
    mark = dict(eventId='synthetic:second', kind='UNRESOLVED_DIRECTION', scope='NOTE', staffIndex=0,
                staffCount=1, strength='UNSPECIFIED', qualifierText='opposed-stem',
                targetEventId=target(notes[0], 'opposed-stem-note-v1:'), evidence=[evidence],
                start=dict(measureIndex=0, quarterBeatOffset=0), end=None)
    from tests.test_musicxml_beams import fixture
    beams = fixture([[0], [1], [2]], [1, 1])
    score = dict(beamSource=beams["beamSource"], firstMeasureNumber=1, notes=notes, measures=[{}], tempoChanges=[], expressiveEvents=[mark])
    return dict(pages=[dict(events=events, measureBeats=[4], totalBeats=4, score=score)])


class OpposedStemExportTest(unittest.TestCase):
    def test_requires_a_real_primary_beam_and_a_unique_mark(self):
        for fault in ('valid', 'duplicate', 'stale', 'no beam'):
            doc = document()
            score = doc['pages'][0]['score']
            marks = score['expressiveEvents']
            if fault == 'duplicate':
                marks.append(dict(marks[0], eventId='another'))
            elif fault == 'stale':
                marks[0]['start']['quarterBeatOffset'] = 2
            elif fault == 'no beam':
                del score['beamSource']
            with tempfile.TemporaryDirectory() as folder:
                path = Path(folder) / 'out.musicxml'
                write_musicxml(doc, path)
                root = ET.parse(path)
            notes = root.findall('.//note[pitch]')
            self.assertEqual(3, len(notes))
            self.assertEqual(fault == 'valid', notes[0].findtext('stem') == 'double', fault)
            if fault != 'no beam':
                self.assertEqual(['begin', 'continue', 'end'], [n.findtext('beam') for n in notes])
