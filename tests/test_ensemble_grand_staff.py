# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import unittest
import xml.etree.ElementTree as ET

from sheet_music_recognition.grand_staff_export import has_complete_pair, join


class EnsembleGrandStaffTest(unittest.TestCase):
    def setUp(self):
        self.root = ET.Element('score-partwise')
        roster = ET.SubElement(self.root, 'part-list')
        for i in range(1, 5):
            ident = f'P{i}'
            ET.SubElement(ET.SubElement(roster, 'score-part', id=ident), 'part-name').text = ident
            measure = ET.SubElement(ET.SubElement(self.root, 'part', id=ident), 'measure', number='1')
            attrs = ET.SubElement(measure, 'attributes')
            ET.SubElement(attrs, 'divisions').text = '4'
            ET.SubElement(attrs, 'clef')
            note = ET.SubElement(measure, 'note')
            ET.SubElement(note, 'pitch').text = ident
            ET.SubElement(note, 'duration').text = '16'
            ET.SubElement(note, 'voice').text = '1'
        self.page = dict(printedGrandStaff=dict(upperStaffIndex=2, lowerStaffIndex=3, staffCount=4),
                         score=dict(notes=[dict(staffIndex=i, staffCount=4) for i in range(4)]))

    def test_joins_only_proved_staves_and_preserves_two_clocks(self):
        self.assertFalse(has_complete_pair([self.page]))
        join(self.root, [self.page], [{'length': 16}], 4, {(2, 4): 'Piano'})
        self.assertEqual(['P1', 'P2', 'P3'], [p.get('id') for p in self.root.findall('part')])
        pair = self.root.find('part[@id="P3"]/measure')
        self.assertEqual('2', pair.findtext('attributes/staves'))
        self.assertEqual('16', pair.findtext('backup/duration'))
        self.assertEqual([('P3','1','1'),('P4','2','2')], [
            (n.findtext('pitch'),n.findtext('staff'),n.findtext('voice')) for n in pair.findall('note')])
        self.assertEqual('Piano',self.root.findtext('part-list/score-part[@id="P3"]/part-name'))

    def test_requires_agreement_and_preserves_independent_exact_pulses(self):
        before = ET.tostring(self.root)
        bars = [{'length': 16}]
        join(self.root, [self.page, {'score': self.page['score']}], bars, 4, {})
        self.assertEqual(before, ET.tostring(self.root))
        join(self.root, [self.page], bars, 4, {}, independent_pulses={'P4'})
        self.assertEqual(before, ET.tostring(self.root))

    def test_empty_edge_is_not_a_lost_brace_or_an_internal_bridge(self):
        pair = dict(printedGrandStaff=dict(upperStaffIndex=0, lowerStaffIndex=1, staffCount=2),
                    score=dict(notes=[dict(staffIndex=i, staffCount=2) for i in range(2)]))
        blank = dict(events=[], measureBeats=[], totalBeats=0,
                     score=dict(notes=[], rests=[], measures=[], firstMeasureNumber=0))
        self.assertTrue(has_complete_pair([blank, blank, pair, blank]))
        self.assertFalse(has_complete_pair([pair, blank, pair]))
        for other in ({}, dict(blank, totalBeats=False), dict(blank, measureBeats=[4]),
                      dict(blank, printedGrandStaff=pair['printedGrandStaff']),
                      dict(blank, score=dict(blank['score'], rests=[{}])),
                      dict(blank, score=dict(blank['score'], playbackDirections=[{}])),
                      dict(blank, score=dict(blank['score'], clockContextSource=dict(partWords=[{}])))):
            self.assertFalse(has_complete_pair([other, pair]))
