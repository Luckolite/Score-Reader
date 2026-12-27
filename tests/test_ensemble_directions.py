# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

from sheet_music_recognition.musicxml import DIVISIONS, write_musicxml


def score(count, upper=None):
    notes, events = [], []
    for measure in range(4):
        for staff in range(count):
            for beat in (0, 2):
                owner = dict(staffCount=count, staffIndex=staff, measureIndex=measure)
                events.append(dict(owner, sourceNoteIndex=len(notes), midi=67, startBeat=4*measure+beat,
                                   durationBeats=2, durationFallback=False))
                notes.append(dict(owner, positionInMeasure=(1+beat)/4, staffStep=2, articulations=0,
                                  pageY=(staff+.5)/count, clefBottomDiatonic=30))
    page = dict(measureBeats=[4]*4, totalBeats=16, events=events,
                score=dict(notes=notes, playbackDirections=[dict(measureBoundary=1, kind=4),
                                                           dict(measureBoundary=3, kind=5)]))
    if upper is not None:
        page['printedGrandStaff'] = dict(staffCount=count, upperStaffIndex=upper, lowerStaffIndex=upper+1)
    return page


def wedge(count, staff, start, stop, sign):
    return dict(staffIndex=staff, staffCount=count, measureIndex=start//4, positionInMeasure=(1+start%4)/4,
                endMeasureIndex=stop//4, endPosition=(1+stop%4)/4, direction=sign, decibels=0)


class EnsembleDirections(unittest.TestCase):
    def export(self, page):
        original = copy.deepcopy(page)
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder)/'score.musicxml'
            write_musicxml(dict(pages=[page]), path)
            root = ET.parse(path)
        self.assertEqual(page, original)
        return root

    def test_wide_ensemble_writes_the_owned_caption_and_level_once(self):
        for count in (8, 9, 16, 17):
            with self.subTest(count=count):
                page = score(count)
                last = count-1
                lane = dict(staffCount=count, staffIndex=last)
                ramp = wedge(count, last, 0, 12, 1)
                cue = dict(lane, kind='UNRESOLVED_DIRECTION', scope='UNRESOLVED', eventId='play',
                           targetEventId=f'expression-column:2:{last}:{count}:1061158912',
                           evidence=[dict(lane, pageIndex=0, sourceId='printed-cue-instruction',
                                          printedText='Play', visualX=.75)])
                page['score'].update(dynamicChanges=[ramp, dict(ramp, direction=0, endMeasureIndex=0, decibels=4)],
                                     techniqueChanges=[dict(lane, measureIndex=0, positionInMeasure=.25, technique=1)],
                                     expressiveEvents=[cue])
                root = self.export(page)
                for part in root.findall('part'):
                    owns = part.get('id') == f'P{count}' and count <= 16
                    self.assertEqual(len(part.findall('.//wedge')), 2 if owns else 0)
                    self.assertEqual(len(part.findall('.//dynamics/f')), int(owns))
                    self.assertEqual([w.text for w in part.findall('.//words')], ['pizz.', 'Play'] if owns else [])

    def test_wedges_pair_across_a_backup_in_both_time_and_document_order(self):
        for count, upper in ((2, 0), (3, 1), (9, 4)):
            for top, bottom in (((0, 10), (2, 14)), ((6, 12), (0, 6)), ((0, 2), (0, 2))):
                with self.subTest(count=count, top=top, bottom=bottom):
                    page = score(count, upper)
                    page['score']['dynamicChanges'] = [wedge(count, upper+1, *bottom, -1),
                                                       wedge(count, upper, *top, 1)]
                    part = self.export(page).find(f'part[@id="P{upper+1}"]')
                    self.assertEqual(len(part.findall('measure')), 4)
                    marks = {}
                    for bar, measure in enumerate(part.findall('measure')):
                        for d in measure.findall('direction'):
                            w = d.find('direction-type/wedge')
                            if w is not None:
                                tick = bar*4*DIVISIONS + int(d.findtext('offset', '0'))
                                marks.setdefault(w.get('number'), []).append(
                                    (int(d.findtext('staff')), w.get('type'), tick))
                    self.assertCountEqual(list(marks.values()), [
                        [(staff, kind, a*DIVISIONS), (staff, 'stop', b*DIVISIONS)]
                        for staff, kind, (a, b) in [(1, 'crescendo', top), (2, 'diminuendo', bottom)]])

    def test_exhausted_join_preserves_each_parts_pulse_and_wedge_ids(self):
        from fractions import Fraction
        from test_musicxml_ornaments import document

        counts = (11, 13)
        page = document([0]*sum(counts))['pages'][0]
        page['measureBeats'] = [1, 1]
        page['printedGrandStaff'] = dict(upperStaffIndex=0, lowerStaffIndex=1, staffCount=2)
        score_data = page['score']
        score_data['dynamicChanges'] = []
        index = 0
        for staff, count in enumerate(counts):
            for step in range(count):
                onset = step/count
                score_data['notes'][index].update(staffIndex=staff, staffCount=2, positionInMeasure=onset)
                page['events'][index].update(staffIndex=staff, staffCount=2, sourceNoteIndex=index, durationFallback=False,
                                             startBeat=onset, midi=72-24*staff, durationBeats=1/count,
                                             writtenPlacement=dict(principalIndex=-1, onsetBeats=onset,
                                                                   durationBeats=1/count))
                index += 1
            for left in range(3):
                for right in range(count-3, count):
                    score_data['dynamicChanges'].append(dict(wedge(2, staff, 0, 2, 1),
                                                            positionInMeasure=left/count, endPosition=right/count))
        parts = self.export(page).findall('part')
        self.assertEqual(['P1', 'P2'], [p.get('id') for p in parts])
        for part, count in zip(parts, counts):
            bar = part.find('measure')
            scale = int(bar.findtext('attributes/divisions'))
            self.assertEqual([Fraction(1, count)]*count,
                             [Fraction(int(n.findtext('duration')), scale) for n in bar.findall('note[pitch]')])
            numbers = {}
            for mark in bar.findall('.//wedge'):
                numbers.setdefault(mark.get('number'), []).append(mark.get('type'))
            self.assertEqual([['crescendo', 'stop']]*9, list(numbers.values()))

    def test_incomplete_wedge_does_not_partially_join_or_renumber(self):
        from sheet_music_recognition.grand_staff_export import join

        for missing in ('stop', 'crescendo'):
            root = ET.Element('score-partwise')
            roster = ET.SubElement(root, 'part-list')
            for ident in ('P1', 'P2'):
                ET.SubElement(ET.SubElement(roster, 'score-part', id=ident), 'part-name').text = ident
                bar = ET.SubElement(ET.SubElement(root, 'part', id=ident), 'measure', number='1')
                ET.SubElement(ET.SubElement(bar, 'attributes'), 'divisions').text = '4'
                for kind in ('crescendo', 'stop'):
                    if ident == 'P2' and kind == missing:
                        continue
                    d = ET.SubElement(bar, 'direction')
                    ET.SubElement(ET.SubElement(d, 'direction-type'), 'wedge', number='1', type=kind)
                    ET.SubElement(d, 'offset').text = '4' if kind == 'stop' else '0'
            original = ET.tostring(root)
            join(root, [score(2, 0)], [dict(length=16)], 4, {})
            self.assertEqual(ET.tostring(root), original)
