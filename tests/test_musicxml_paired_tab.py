# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Synthetic paired guitar attacks and their independent navigation clocks."""
from copy import deepcopy
from fractions import Fraction
import struct
from tempfile import TemporaryDirectory
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET

from score_reader.musicxml import write_musicxml


def mark(kind, key, payload):
    source = 'paired-tab-' + kind
    return dict(eventId=f'{source}:0:{key}', kind='UNRESOLVED_DIRECTION', scope='PART',
                start=dict(measureIndex=0, quarterBeatOffset=0), end=None, staffIndex=0,
                staffCount=1, targetEventId=payload, strength='UNSPECIFIED', qualifierText=source,
                evidence=[dict(sourceId=source, pageIndex=0, visualX=.25, staffIndex=0,
                               staffCount=1, printedText='')])


def guitar(tuning='64,59,55,50,45,40'):
    marks = [mark('tuning', 'tuning', tuning)]
    events, notes = [], []
    for i, (midi, string, fret, step) in enumerate(((64, 1, 0, 0), (60, 2, 1, -2), (67, 1, 3, 2))):
        fields = dict(staffIndex=0, staffCount=1, measureIndex=0)
        position = .25 if i < 2 else .5
        bits, = struct.unpack('>i', struct.pack('>f', position))
        notes.append(dict(fields, staffStep=step, positionInMeasure=position))
        events.append(dict(fields, midi=midi, startBeat=int(i == 2), durationBeats=1, sourceNoteIndex=i))
        marks.append(mark('fret', i, f'{bits}:{step}:{string}:{fret}'))
    return dict(events=events, measureBeats=[4], score=dict(notes=notes, expressiveEvents=marks))


def export(*pages):
    doc = dict(pages=pages)
    before = deepcopy(doc)
    with TemporaryDirectory() as folder:
        path = Path(folder)/'score.musicxml'
        write_musicxml(doc, path)
        assert before == doc
        return ET.parse(path).getroot()


class PairedTabTest(unittest.TestCase):
    def test_tab_projection_copies_the_exact_irregular_written_clock(self):
        page = guitar()
        event, note = page['events'][0], page['score']['notes'][0]
        page['events'], page['score']['notes'] = [], []
        page['score']['expressiveEvents'] = page['score']['expressiveEvents'][:2]
        page['measureBeats'] = [1]
        for i in range(13):
            page['events'].append(dict(event, sourceNoteIndex=i, startBeat=i / 13,
                durationBeats=1 / 13, writtenPlacement=dict(principalIndex=-1, onsetBeats=i / 13,
                                                               durationBeats=1 / 13)))
            page['score']['notes'].append(dict(note, positionInMeasure=.25 + i * .04))
        standard, tab = export(page).findall('part')
        for part in (standard, tab):
            measure = part.find('measure')
            scale = int(measure.findtext('attributes/divisions'))
            self.assertEqual([Fraction(1, 13)] * 13,
                             [Fraction(int(n.findtext('duration')), scale)
                              for n in measure.findall('note')])

    def test_tuning_and_frets_are_aligned_without_second_playback(self):
        root = export(guitar(), guitar())
        self.assertEqual(['Guitar', 'TAB'], [n.text for n in root.iter('part-name')])
        standard, tab = root.findall('part')
        self.assertEqual('TAB', tab.findtext('measure/attributes/clef/sign'))
        self.assertEqual('6', tab.findtext('.//staff-lines'))
        self.assertEqual([('1', 'E', '2'), ('6', 'E', '4')],
                         [(n.get('line'), n.findtext('tuning-step'), n.findtext('tuning-octave'))
                          for n in tab.findall('.//staff-tuning')[::5]])
        self.assertEqual(6, len(tab.findall('.//note/cue')))
        self.assertFalse(standard.findall('.//cue'))
        self.assertFalse(tab.findall('.//sound'))
        self.assertEqual(['1','0','3']*2, [n.text for n in tab.iter('fret')])
        self.assertEqual(['2','1','1']*2, [n.text for n in tab.iter('string')])
        for part in (standard, tab):
            self.assertEqual(2, len(part.findall('.//chord')))
            self.assertEqual(1, len(part.findall('.//print[@new-page="yes"]')))
            self.assertEqual(2, len(part.findall('measure')))
        self.assertEqual([n.text for n in standard.iter('duration')], [n.text for n in tab.iter('duration')])

    def test_seven_string_altered_tuning(self):
        tab = export(guitar('64,59,55,50,45,40,34')).find("part[@id='P2']")
        self.assertIsNotNone(tab)
        low = tab.find(".//staff-tuning[@line='1']")
        self.assertEqual(['A','1','1'], [n.text for n in low])
        self.assertEqual('7', tab.findtext('.//staff-lines'))

    def test_conflicts_and_stale_frets_do_not_survive(self):
        for issue in ('duplicate', 'retune', 'wrong-slot', 'staff'):
            with self.subTest(issue=issue):
                p = guitar()
                marks = p['score']['expressiveEvents']
                if issue == 'duplicate':
                    marks.append(dict(marks[1], targetEventId='1048576000:0:2:5'))
                elif issue == 'retune':
                    p['events'][0]['midi'] = 65
                elif issue == 'staff':
                    marks[1]['staffIndex'] = 1
                else:
                    p['events'][0]['sourceNoteIndex'] = 1
                root = export(p)
                self.assertEqual(['1', '3'], [n.text for n in root.find('part').iter('fret')])

    def test_missing_or_different_tunings_retain_standard_part(self):
        first = guitar()
        second = guitar('64,59,55,50,45,38')
        self.assertEqual(1, len(export(first, second).findall('part')))
        first['score']['expressiveEvents'].pop(0)
        root = export(first)
        self.assertFalse(root.findall('.//fret'))
        self.assertFalse(root.findall('.//staff-tuning'))

    def test_split_attack_shows_fret_once(self):
        p = guitar()
        p['events'][2].update(durationBeats=2.5)
        root = export(p)
        for part in root.findall('part'):
            self.assertEqual(['1','0','3'], [n.text for n in part.iter('fret')])
        self.assertEqual(2, len(root.findall('part/measure/note/tie')))

    def test_alternate_layouts_do_not_merge_cues_or_discard_tuning(self):
        from tests.test_sheet_layouts import layouts
        with TemporaryDirectory() as folder:
            path = Path(folder)/'score.musicxml'
            write_musicxml(dict(pages=[guitar('64,59,55,50,45,40,34')]), path)
            for layout in ('single-staff', 'guitar'):
                with self.subTest(layout=layout):
                    root = ET.parse(layouts.prepare(path, Path(folder)/'view.musicxml', layout)).getroot()
                    self.assertEqual(1, len(root.findall('part')))
                    self.assertEqual(3, len(root.findall('.//note/pitch')))
                    self.assertFalse(root.findall('.//cue'))
                    self.assertFalse(root.findall('.//part-group'))
                    self.assertEqual(['1','0','3'], [n.text for n in root.iter('fret')])
                    if layout == 'guitar':
                        self.assertEqual('7', root.findtext('.//staff-lines'))
                        self.assertEqual('1', root.findtext('.//staff-tuning/tuning-alter'))
                        self.assertEqual('TAB', root.findtext('.//clef/sign'))
                    else:
                        self.assertIsNone(root.find('.//staff-tuning'))


class FretTransitionTest(unittest.TestCase):
    def test_hammer_pull_slide_chain_uses_each_endpoint_once(self):
        p = guitar()
        p['score'] = {}
        p['events'] = [dict(staffIndex=0, staffCount=1, startBeat=i, durationBeats=1, midi=midi,
                            guitarEffect=dict(type=kind, semitones=delta, vibrato=i==2))
                       for i, (midi, kind, delta) in enumerate([
                           (60,'none',0), (64,'hammer_on',-4), (62,'pull_off',2), (65,'slide',-3)])]
        root = export(p)
        for tag in ('hammer-on', 'pull-off', 'slide'):
            self.assertEqual([('start','1'),('stop','1')], [(n.get('type'), n.get('number'))
                                                          for n in root.iter(tag)])
        self.assertEqual(['vibrato'], [n.text for n in root.iter('other-notation')])

    def test_paired_attack_uses_only_the_verified_matching_string(self):
        p = guitar()
        p['events'][2]['guitarEffect'] = dict(type='hammer_on', semitones=-3)
        root = export(p)
        for part in root.findall('part'):
            self.assertEqual(['start','stop'], [n.get('type') for n in part.iter('hammer-on')])
            self.assertEqual(['1','1'], [n.findtext('string') for n in part.findall('.//technical[hammer-on]')])

    def test_mismatched_string_or_gap_keeps_text_without_fabricating_endpoint(self):
        for issue in ('string', 'gap', 'reversed', 'ambiguous'):
            p = guitar()
            p['events'][2]['guitarEffect'] = dict(type='hammer_on', semitones=-3)
            if issue == 'string':
                p['events'][2]['guitarEffect']['semitones'] = -7
            elif issue == 'gap':
                p['events'][2]['startBeat'] = 2
            elif issue == 'reversed':
                p['events'][2]['guitarEffect']['type'] = 'pull_off'
            else:
                p['score'] = {}
                p['events'][1]['midi'] = 64
            root = export(p)
            self.assertFalse(root.findall('.//hammer-on') + root.findall('.//pull-off'))
            self.assertEqual(1, len(root.findall('.//other-notation')))

    def test_partial_fret_evidence_never_creates_half_a_tab_slide(self):
        from tests.original_numbering_repro import chain
        p = chain(3)['pages'][0]
        for i, event in enumerate(p['events']):
            event['sourceNoteIndex'] = i
        marks = [mark('tuning', 'tuning', '64,59,55,50,45,40')]
        for i in (1, 2):
            fret = mark('fret', i, f'1056964608:{5+i}:1:{8+i}')
            fret['start']['measureIndex'] = i
            marks.append(fret)
        p['score']['expressiveEvents'] = marks
        standard, tab = export(p).findall('part')
        self.assertEqual(4, len(standard.findall('.//slide')))
        self.assertEqual(['start', 'stop'], [n.get('type') for n in tab.iter('slide')])
