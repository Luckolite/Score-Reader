# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Original score fixture for staff identity at an expanded system."""
import copy
from pathlib import Path
import tempfile
import unittest
from xml.etree import ElementTree

from sheet_music_recognition.musicxml import DIVISIONS, write_musicxml


def document(opening=True, spaced=True, known_bass=True):
    source, events, measures = [], [], []
    rows = [(0.1, (0.12, 0.18) if opening else (0.12, 0.20, 0.26)),
            (0.35, (0.37, 0.47, 0.53) if spaced else (0.37, 0.43, 0.49)),
            (0.65, (0.67, 0.77, 0.83))]
    for measure, (top, centers) in enumerate(rows):
        count = len(centers)
        measures.append(dict(top=top, bottom=centers[-1]+.02, left=.1, right=.9))
        for lane,y in enumerate(centers):
            bass = lane == count - 1
            clef = (18 if known_bass else -1) if bass else 30
            role = lane + (count == 2)
            for beat in range(3):
                fields = dict(measureIndex=measure, staffCount=count, staffIndex=lane)
                source.append(dict(fields, pageY=y, clefBottomDiatonic=clef))
                events.append(dict(fields, startBeat=measure*4+beat, durationBeats=1,
                                   sourceNoteIndex=len(source)-1, clefInferred=clef<0,
                                   midi=(72,64,48)[role]+beat))
    return dict(pages=[dict(score=dict(measures=measures,notes=source),
                            measureBeats=[4]*len(rows),events=events)])


class MixedStaffLayoutTests(unittest.TestCase):
    def render(self, score):
        before = copy.deepcopy(score)
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'opening.musicxml'
            write_musicxml(score, path)
            root = ElementTree.parse(path).getroot()
        self.assertEqual(before,score)
        return root

    def test_piano_keeps_its_parts_when_an_upper_staff_enters(self):
        for known in (True, False):
            with self.subTest(known_bass=known):
                root = self.render(document(known_bass=known))
                parts = root.findall('part')
                self.assertEqual(['P1','P2','P3'],[part.get('id') for part in parts])
                self.assertEqual([0,3,3],[len(part.findall('measure[1]/note[pitch]')) for part in parts])
                self.assertEqual([3,3,3],[len(part.findall('measure[2]/note[pitch]')) for part in parts])
                for part, first in zip(parts, ('5','4','3')):
                    note = part.find('measure[2]/note[pitch]')
                    self.assertEqual(first, note.findtext('pitch/octave'))
                    self.assertEqual(str(DIVISIONS), note.findtext('duration'))
                self.assertEqual('F', parts[2].findtext('measure[1]/attributes/clef/sign'))

    def test_equally_spaced_trio_is_ambiguous(self):
        root = self.render(document(spaced=False))
        self.assertEqual([3,3,0],[len(part.findall('measure[1]/note[pitch]'))
                                 for part in root.findall('part')])

    def test_stable_staff_roster_preserves_existing_ownership(self):
        root = self.render(document(opening=False))
        self.assertEqual([3,3,3],[len(part.findall('measure[1]/note[pitch]'))
                                 for part in root.findall('part')])

def multipage(boundary=False, gapped=False):
    template=document()['pages'][0]
    rows=((0,), (1, 2), (0, 1), (2,))
    pages=[]
    number=1
    for i, indices in enumerate(rows):
        notes, events, measures=[], [], []
        for j, source in enumerate(indices):
            region=template['score']['measures'][source]
            top=.1+.24*j
            delta=top-region['top']
            measures.append(dict(region, top=top, bottom=region['bottom']+delta))
            for note, event in zip(template['score']['notes'],template['events'],strict=True):
                if note['measureIndex'] != source:
                    continue
                notes.append(dict(note,measureIndex=j,pageY=note['pageY']+delta))
                events.append(dict(event,measureIndex=j,sourceNoteIndex=len(notes)-1,
                                   startBeat=event['startBeat']+4*(j-source)))
        index=i+(gapped and i>=2)
        origin=dict(documentSha256=('b' if boundary and i>=2 else 'a')*64,
                    physicalPageIndex=index,physicalPageCount=5 if gapped else 4,
                    width=801,height=1198,rasterSha256=str(i+1)*64,labelsSha256=str(i+5)*64)
        pages.append(dict(measureBeats=[4]*len(indices),events=events,sourcePage=index+1,
                          score=dict(notes=notes,measures=measures,firstMeasureNumber=number,
                                     clockContextSource=dict(origin=origin))))
        number+=len(indices)
    return dict(pages=pages)


class MultiPageRosterTests(unittest.TestCase):
    render = MixedStaffLayoutTests.render
    def test_restores_hidden_voice_on_its_original_part_after_return(self):
        root = self.render(multipage())
        self.assertEqual([[0,3,3,0,3,3],[3]*6,[3]*6],
                         [[len(bar.findall('note[pitch]')) for bar in part.findall('measure')]
                          for part in root.findall('part')])

    def test_document_gap_and_independent_origins_cannot_share_roles(self):
        for boundary,gapped in ((True, False),(False, True)):
            with self.subTest(boundary=boundary,gapped=gapped):
                root = self.render(multipage(boundary,gapped))
                self.assertEqual([3,3,0],[len(part.findall('measure[1]/note[pitch]'))
                                         for part in root.findall('part')])
