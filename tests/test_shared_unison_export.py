# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""A second head on a shared stem is silent."""
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET

from sheet_music_recognition._printed_note_marks import target
from sheet_music_recognition.musicxml import write_musicxml


def document():
    notes, events = [], []
    for i, (step, midi, beat) in enumerate(((0, 60, 0), (2, 64, .5))):
        notes.append(dict(measureIndex=0, positionInMeasure=.2 + .25 * beat, pageY=.4 - step * .02,
                          staffStep=step, staffIndex=0, staffCount=1))
        events.append(dict(measureIndex=0, staffIndex=0, staffCount=1, sourceNoteIndex=i,
                           startBeat=beat, durationBeats=.5, midi=midi, durationFallback=False,
                           tiedFromPrevious=False))
    evidence = dict(sourceId='printed-shared-unison', printedText='unison', pageIndex=0,
                    visualX=.2, staffIndex=0, staffCount=1)
    mark = dict(eventId='synthetic:second', kind='UNRESOLVED_DIRECTION', scope='NOTE', staffIndex=0,
                staffCount=1, strength='UNSPECIFIED', qualifierText='shared-unison',
                targetEventId=target(notes[1], 'shared-unison-note-v1:'), evidence=[evidence],
                start=dict(measureIndex=0, quarterBeatOffset=.5), end=None)
    score = dict(firstMeasureNumber=1, notes=notes, measures=[{}], tempoChanges=[], expressiveEvents=[mark])
    return dict(pages=[dict(events=events, measureBeats=[4], totalBeats=4, score=score)])


class SharedUnisonExportTest(unittest.TestCase):
    def test_one_silent_member_at_the_proved_attack(self):
        for fault in ('valid', 'duplicate', 'stale', 'symbol'):
            doc = document()
            marks = doc['pages'][0]['score']['expressiveEvents']
            if fault == 'duplicate':
                marks.append(dict(marks[0], eventId='another'))
            elif fault == 'stale':
                marks[0]['start']['quarterBeatOffset'] = 2
            elif fault == 'symbol':
                marks[0]['evidence'][0]['printedText'] = '+'
            with tempfile.TemporaryDirectory() as folder:
                path = Path(folder) / 'out.musicxml'
                write_musicxml(doc, path)
                root = ET.parse(path)
            notes = root.findall('.//note[pitch]')
            self.assertEqual(2, sum(n.find('cue') is None for n in notes))
            self.assertEqual(3 if fault == 'valid' else 2, len(notes))
            if fault == 'valid':
                self.assertIsNotNone(notes[-1].find('chord'))
                self.assertIsNotNone(notes[-1].find('cue'))
                self.assertEqual('full', notes[-1].find('type').get('size'))
                for key in ('pitch/step', 'pitch/octave', 'duration', 'voice'):
                    self.assertEqual(notes[1].findtext(key), notes[2].findtext(key))
