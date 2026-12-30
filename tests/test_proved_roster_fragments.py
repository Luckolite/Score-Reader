# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""A physical fragment or beam must corroborate a previously proved staff pair."""
from copy import deepcopy
from pathlib import Path
import tempfile
import unittest
from xml.etree import ElementTree as ET

from sheet_music_recognition import write_musicxml
from sheet_music_recognition.staff_layout import has_accompaniment, has_braced_accompaniment, retain


def continued_page(counts):
    measures, notes, events, braces = [], [], [], []
    beats = [2,2,4,4,4]
    for m, count in enumerate(counts):
        top = .06 + m*.16
        region = dict(left=.1, right=.9, top=top, bottom=top+.12)
        bounds = list(region.values())
        measures.append(region)
        braces.append(dict(firstMeasureIndex=m, measureCount=1, staffCount=count,
                           openingBounds=bounds, closingBounds=bounds))
        for lane in range(count):
            fields = dict(measureIndex=m, staffCount=count, staffIndex=lane)
            for beat in range(2):
                notes.append(dict(fields, pageY=top+.025+.04*lane,
                                  clefBottomDiatonic=18 if lane==count-1 else 30))
                role = lane + (count == 2)
                events.append(dict(fields, sourceNoteIndex=len(notes)-1, startBeat=sum(beats[:m])+beat,
                                   durationBeats=1, midi=(75,65,49)[role]+beat))
    return dict(measureBeats=beats, events=events, printedSystemBraces=braces,
                printedMeasureContinuations=[1], score=dict(notes=notes, measures=measures))


def enclosed_crossing():
    edges = dict(left=.1, right=.9, top=.1, bottom=.6)
    heads = ((0,0,1,72,.2,30,0),(1,1,1,64,.4,30,0),
             (2,0,.5,48,.55,18,1),(1,.5,.5,65,.4,30,-1))
    notes, events = [], []
    anchors = [dict(pageIndex=0,noteIndex=i) for i in range(len(heads))]
    for i,(staff,time,duration,midi,y,clef,stem) in enumerate(heads):
        fields = dict(measureIndex=0,staffCount=3,staffIndex=staff)
        notes.append(dict(fields,pageY=y,clefBottomDiatonic=clef,staffStep=0,
                          positionInMeasure=.1+.2*time,stemDirection=stem,beamCount=int(duration==.5),
                          crossStaffBeam=i in (2,3)))
        events.append(dict(fields,startBeat=time,durationBeats=duration,midi=midi,sourceNoteIndex=i))
    source = dict(noteOrigins=anchors,detachedColumns=[],groups=[dict(id='source-pair',
                  columns=[dict(members=[anchors[i]]) for i in (2,3)],bridges=[1],hooks=[])])
    brace = dict(firstMeasureIndex=0,measureCount=1,staffCount=3,
                 openingBounds=list(edges.values()),closingBounds=list(edges.values()))
    return dict(score=dict(notes=notes,measures=[edges],beamSource=source),
                events=events,measureBeats=[4],printedSystemBraces=[brace])


class ProvedRosterFragmentsTests(unittest.TestCase):
    def export(self, page):
        doc = dict(pages=[page])
        copy = deepcopy(doc)
        with tempfile.TemporaryDirectory() as folder:
            target = Path(folder)/'score.musicxml'
            write_musicxml(doc,target)
            root = ET.parse(target).getroot()
        self.assertEqual(copy,doc)
        return root

    def test_continued_opening_keeps_its_piano_and_the_next_written_bar(self):
        page = continued_page((2,2,2,3,3))
        self.assertTrue(has_accompaniment(dict(pages=[page])))
        voice,piano = self.export(page).findall('part')
        self.assertEqual([0,0,2,2],[len(m.findall('note[pitch]')) for m in voice.findall('measure')])
        self.assertEqual([8,4,4,4],[len(m.findall('note[pitch]')) for m in piano.findall('measure')])
        self.assertEqual('2',piano.findtext('measure/attributes/staves'))

    def test_continuation_needs_both_proved_equal_rosters(self):
        for page in (continued_page((2,3,3,3,3)),continued_page((2,2,2,3,3))):
            if page['score']['notes'][4]['staffCount'] == 2:
                page.pop('printedSystemBraces')
            self.assertFalse(has_accompaniment(dict(pages=[page])))

    def test_source_crossing_flags_keep_the_beam_inside_the_piano(self):
        page = enclosed_crossing()
        self.assertTrue(has_braced_accompaniment(dict(pages=[page])))
        voice,piano = self.export(page).findall('part')
        self.assertEqual(1,len(voice.findall('measure/note[pitch]')))
        self.assertEqual(3,len(piano.findall('measure/note[pitch]')))
        self.assertEqual(['begin','end'],[n.text for n in piano.findall('.//note/beam')])
        self.assertEqual(['2','1'],[n.findtext('staff') for n in piano.findall('.//note[beam]')])

    def test_flags_cannot_replace_brace_or_beam_owners(self):
        page = enclosed_crossing()
        for field in ('printedSystemBraces','beamSource','vocal'):
            damaged = deepcopy(page)
            if field == 'printedSystemBraces':
                damaged.pop(field)
            elif field == 'beamSource':
                damaged['score'].pop(field)
            else:
                damaged['score']['notes'][0]['crossStaffBeam']=True
            self.assertFalse(has_braced_accompaniment(dict(pages=[damaged])),field)

    def test_saved_roster_is_rechecked_when_the_owned_crossing_changes(self):
        page = continued_page((2,2,2,3,3))
        notes = page['score']['notes']
        indices = [i for i,n in enumerate(notes) if n['measureIndex']==3 and n['staffIndex'] in (1,2)][::2]
        origins = [dict(pageIndex=0,noteIndex=i) for i in range(len(notes))]
        for i in indices:
            notes[i]['crossStaffBeam']=True
        page['score']['beamSource'] = dict(noteOrigins=origins,detachedColumns=[],groups=[
            dict(id='piano',columns=[dict(members=[origins[i]]) for i in indices],bridges=[1],hooks=[])])
        doc = retain(dict(pages=[page]))
        self.assertIn('logicalStaffLayout',doc)
        broken = deepcopy(doc)
        broken['pages'][0]['score'].pop('beamSource')
        self.assertFalse(has_accompaniment(broken))
