# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import unittest
from xml.etree import ElementTree as ET

from sheet_music_recognition.beam_export import (WrittenColumn, finish_crossed_beams,
                                                  finish_owned_crossings)


class CrossedBeamTest(unittest.TestCase):
    def setUp(self):
        self.measure = ET.Element('measure')

        def add(staff, *, rest=False, chord=False, duration=1, beam=None):
            note = ET.SubElement(self.measure, 'note')
            if chord:
                ET.SubElement(note, 'chord')
            ET.SubElement(note, 'rest' if rest else 'pitch')
            ET.SubElement(note, 'duration').text = str(duration)
            ET.SubElement(note, 'voice').text = str(1 if staff == 1 else 5)
            ET.SubElement(note, 'type').text = '16th' if duration == 1 else 'eighth'
            if not rest:
                ET.SubElement(note, 'stem').text = 'down' if staff == 1 else 'up'
            ET.SubElement(note, 'staff').text = str(staff)
            if beam:
                for level in ('1', '2'):
                    ET.SubElement(note, 'beam', number=level).text = beam
            return note

        add(1, beam='begin')
        self.anchor = add(1, beam='end')
        self.member = add(1, chord=True)
        self.gap = add(1, rest=True, duration=2)
        ET.SubElement(ET.SubElement(self.measure, 'backup'), 'duration').text = '4'
        add(2, rest=True)
        add(2, rest=True)
        self.last = add(2)
        add(2, rest=True)
        self.marked = {self.member, self.last}

    def test_marked_chord_member_keeps_the_written_staff_and_both_rails(self):
        finish_crossed_beams(self.measure, self.marked, 4)
        self.assertEqual(['continue', 'continue'], [b.text for b in self.anchor.findall('beam')])
        self.assertEqual(['end', 'end'], [b.text for b in self.last.findall('beam')])
        self.assertEqual('1', self.last.findtext('voice'))
        self.assertEqual('2', self.last.findtext('staff'))
        self.assertEqual('1', self.gap.findtext('duration'))
        self.assertEqual(1, len(self.measure.findall("note[@print-object='no']/rest")))
        for v in ('1', '5'):
            self.assertEqual(4, sum(int(n.findtext('duration')) for n in self.measure.findall('note')
                                    if n.findtext('voice') == v and n.find('chord') is None))

    def test_one_mark_is_insufficient(self):
        before = ET.tostring(self.measure)
        finish_crossed_beams(self.measure, {self.last}, 4)
        self.assertEqual(before, ET.tostring(self.measure))

    def test_annotated_rest_is_not_consumed(self):
        ET.SubElement(self.gap, 'notations')
        before = ET.tostring(self.measure)
        finish_crossed_beams(self.measure, self.marked, 4)
        self.assertEqual(before, ET.tostring(self.measure))

    def test_misaligned_target_is_not_moved(self):
        self.measure.find('backup/duration').text = '3'
        before = ET.tostring(self.measure)
        finish_crossed_beams(self.measure, self.marked, 4)
        self.assertEqual(before, ET.tostring(self.measure))


class OwnedCrossedEighthTest(unittest.TestCase):
    def setUp(self):
        self.root = ET.Element('score-partwise')
        self.measure = ET.SubElement(ET.SubElement(self.root, 'part'), 'measure')
        def add(staff, voice, *, rest=False, chord=False):
            note = ET.SubElement(self.measure, 'note')
            if chord:
                ET.SubElement(note, 'chord')
            ET.SubElement(note, 'rest' if rest else 'pitch')
            ET.SubElement(note, 'duration').text = '2'
            ET.SubElement(note, 'voice').text = str(voice)
            ET.SubElement(note, 'type').text = 'eighth'
            if not rest:
                ET.SubElement(note, 'stem').text = 'up'
            ET.SubElement(note, 'staff').text = str(staff)
            return note
        self.gap = add(1, 1, rest=True)
        self.upper = add(1, 1)
        self.chord = add(1, 1, chord=True)
        ET.SubElement(ET.SubElement(self.measure, 'backup'), 'duration').text = '4'
        self.lower = add(2, 3)
        add(2, 3, rest=True)
        self.groups = [([['low'], ['high','chord']], [1], [])]
        self.columns = {
            frozenset({'low'}): WrittenColumn(self.lower, 'P2', 0, 1, 0, 2),
            frozenset({'high','chord'}): WrittenColumn(self.upper, 'P1', 0, 1, 2, 4),
        }

    def test_retained_lower_to_upper_eighth_beam_keeps_both_staves(self):
        finish_owned_crossings(self.root, self.groups, self.columns, 4)
        self.assertEqual('begin', self.lower.findtext('beam'))
        self.assertEqual('end', self.upper.findtext('beam'))
        self.assertEqual('2', self.lower.findtext('staff'))
        self.assertEqual('1', self.lower.findtext('voice'))
        self.assertEqual('1', self.chord.findtext('voice'))
        self.assertEqual(1, len(self.measure.findall("note[@print-object='no']/rest")))
        self.assertEqual(3, len(self.measure.findall('note/pitch')))
        self.assertEqual(4, sum(int(n.findtext('duration')) for n in self.measure.findall('note')
                               if n.findtext('voice') == '1' and n.find('chord') is None))

    def test_annotated_rest_and_unowned_beam_are_retained(self):
        ET.SubElement(self.gap, 'notations')
        before = ET.tostring(self.root)
        finish_owned_crossings(self.root, self.groups, self.columns, 4)
        self.assertEqual(before, ET.tostring(self.root))
        self.gap.remove(self.gap.find('notations'))
        before = ET.tostring(self.root)
        finish_owned_crossings(self.root, [], self.columns, 4)
        self.assertEqual(before, ET.tostring(self.root))

    def test_source_rest_is_not_consumed_even_when_rendered_plain(self):
        before = ET.tostring(self.root)
        finish_owned_crossings(self.root, self.groups, self.columns, 4, [(0, 2)])
        self.assertEqual(before, ET.tostring(self.root))

def _braced_ensemble_document(proof):
    edges = dict(left=.1, right=.9, top=.12, bottom=.75)
    values=((0,0,1,72,.2,30,0),(.11,1,.5,64,.56,30,-1),
            (.30,2,.5,48,.72,18,1),(.4,1,.5,65,.56,30,-1))
    notes,events=[],[]
    for index,((x,staff,duration,pitch,y,clef,stem),start) in enumerate(zip(values,(0,0,.5,1))):
        fields=dict(staffIndex=staff,staffCount=3,measureIndex=0)
        notes.append(dict(fields,pageY=y,positionInMeasure=x,clefBottomDiatonic=clef,staffStep=0,
                          stemDirection=stem,beamCount=int(duration==.5)))
        events.append(dict(fields,startBeat=start,durationBeats=duration,midi=pitch,sourceNoteIndex=index))
    score=dict(measures=[edges],notes=notes)
    anchors=[dict(pageIndex=0,noteIndex=i) for i in range(4)]
    if proof:
        score['beamSource']=dict(groups=[dict(id='piano-edge',columns=[dict(members=[anchors[i]]) for i in (2,3)],
                                    bridges=[1],hooks=[])],detachedColumns=[],noteOrigins=anchors)
    brace=dict(firstMeasureIndex=0,measureCount=1,staffCount=3,
               openingBounds=list(edges.values()),closingBounds=list(edges.values()))
    page=dict(score=score,events=events,measureBeats=[4],printedSystemBraces=[brace])
    return dict(pages=[page])

class BracedEnsembleCrossingTests(unittest.TestCase):
    def test_only_piano_contains_the_owned_crossing(self):
        from pathlib import Path
        from tempfile import TemporaryDirectory
        from sheet_music_recognition.musicxml import write_musicxml

        for proof in (True, False):
            with self.subTest(proof=proof), TemporaryDirectory() as directory:
                path = Path(directory) / 'crossing.musicxml'
                write_musicxml(_braced_ensemble_document(proof), path)
                voice, piano = ET.parse(path).findall('part')
                self.assertEqual(1, len(voice.findall('measure/note/pitch')))
                self.assertEqual(3, len(piano.findall('measure/note/pitch')))
                beamed = piano.findall('measure/note[beam]')
                self.assertEqual(['begin', 'end'] if proof else [], [n.findtext('beam') for n in beamed])
                if proof:
                    self.assertEqual(['2', '1'], [n.findtext('staff') for n in beamed])
                    self.assertEqual(1, len({n.findtext('voice') for n in beamed}))

    def test_joins_anchored_arms_without_splitting_the_piano_voice(self):
        from pathlib import Path
        from tempfile import TemporaryDirectory
        from sheet_music_recognition.musicxml import write_musicxml

        edges=dict(left=.1,right=.9,top=.12,bottom=.75)
        rows=[(0,.1,.2,0,1,72,0), (2,.12,.72,0,.25,48,1), (2,.2,.72,.25,.25,49,1),
              (1,.3,.56,.5,.5,60,-1), (1,.45,.56,1,.5,61,-1)]
        notes,events=[],[]
        for index, (staff,x,y,start,duration,pitch,stem) in enumerate(rows):
            fields=dict(staffIndex=staff,staffCount=3,measureIndex=0)
            notes.append(dict(fields,pageY=y,positionInMeasure=x,clefBottomDiatonic=18 if staff==2 else 30,
                              staffStep=0,stemDirection=stem,beamCount={.25:2,.5:1,1:0}[duration]))
            events.append(dict(fields,startBeat=start,durationBeats=duration,midi=pitch,sourceNoteIndex=index))
        anchors=[dict(pageIndex=0,noteIndex=i) for i in range(5)]
        def group(id,indices,rails):
            return dict(id=id,columns=[dict(members=[anchors[i]]) for i in indices],bridges=rails,hooks=[])
        for crossing in (False, True):
            with self.subTest(crossing=crossing), TemporaryDirectory() as directory:
                groups = ([group('chain', [1, 2, 3, 4], [3, 1, 1])] if crossing
                          else [group('left', [1, 2], [3]), group('right', [3, 4], [1])])
                score = dict(measures=[edges], notes=notes,
                             beamSource=dict(groups=groups, detachedColumns=[], noteOrigins=anchors))
                brace = dict(firstMeasureIndex=0, measureCount=1, staffCount=3,
                             openingBounds=list(edges.values()), closingBounds=list(edges.values()))
                out = Path(directory) / 'crossing.musicxml'
                write_musicxml(dict(pages=[dict(score=score, events=events, measureBeats=[4],
                                               printedSystemBraces=[brace])]), out)
                voice, piano = ET.parse(out).findall('part')
                self.assertEqual(1, len(voice.findall('measure/note/pitch')))
                self.assertEqual(4, len(piano.findall('measure/note/pitch')))
                primary = [b.text for b in piano.findall("measure/note/beam[@number='1']")]
                self.assertEqual(['begin', 'continue', 'continue', 'end'] if crossing
                                 else ['begin', 'end', 'begin', 'end'], primary)
                if crossing:
                    self.assertEqual(1, len({n.findtext('voice') for n in piano.findall('measure/note[beam]')}))
