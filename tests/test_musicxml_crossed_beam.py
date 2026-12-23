# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import unittest
from xml.etree import ElementTree as ET

from sheet_music_recognition.beam_export import finish_crossed_beams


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
