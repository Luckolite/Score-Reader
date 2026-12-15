# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Written endpoints and simultaneous grace accidentals."""
import unittest

from tests import test_musicxml_grace as grace
from tests.test_musicxml_ornaments import document
from tests.test_musicxml_paired_tab import export


class WrittenSpanTest(unittest.TestCase):
    def test_grace_chord_signs_are_simultaneous(self):
        for after in (True, False):
            p = grace.MusicXmlGraceTests.grace_chord(after)['pages'][0]
            notes = export(p).findall('.//note[grace]')
            self.assertEqual(['natural', 'sharp'], [n.findtext('accidental') for n in notes])

    def test_ambiguous_gliss_owner_cannot_leave_two_starts(self):
        p = document([0]*3)['pages'][0]
        for e in p['events'][:2]:
            e['glissando'] = dict(style='white_keys', targetMidi=67)
        p['events'][2].update(startBeat=1, midi=67)
        self.assertFalse(export(p).findall('.//glissando'))

    def test_gliss_chooses_unique_pitched_chord_member(self):
        p = document([0]*3)['pages'][0]
        p['events'][0]['glissando'] = dict(style='white_keys', targetMidi=64)
        for e in p['events'][1:]:
            e.update(startBeat=1)
        notes = export(p).findall('.//note[pitch]')
        self.assertEqual([['start'], ['stop'], []],
                         [[g.get('type') for g in n.iter('glissando')] for n in notes])

    def test_single_head_trill_waves_reuse_numbers_in_written_order(self):
        p = document([32 | 256]*17)['pages'][0]
        root = export(p)
        waves = root.findall('.//wavy-line')
        self.assertEqual(['start','stop']*17, [n.get('type') for n in waves])
        self.assertEqual({'1'}, {n.get('number') for n in waves})

    def test_grand_staff_has_one_score_tempo_and_independent_hairpin_pairs(self):
        from tests.test_hairpin_export import document as hairpins
        from tests.test_expressive_performance import expression
        p = hairpins()['pages'][0]
        p['printedGrandStaff'] = dict(upperStaffIndex=0, lowerStaffIndex=1, staffCount=2)
        score = p['score']
        score['notes'] = [dict(n, staffCount=2, staffIndex=i) for i in range(2) for n in score['notes']]
        p['events'] = [dict(n, staffCount=2, staffIndex=i, sourceNoteIndex=2*i+j, midi=n['midi']-12*i)
                       for i in range(2) for j, n in enumerate(p['events'])]
        for n in [*p['events'][1::2], *score['notes'][1::2]]:
            n['measureIndex'] = 1
        for n in p['events'][1::2]:
            n['startBeat'] = 5
        p['measureBeats'] = [4,4]
        score['dynamicChanges'] = [dict(score['dynamicChanges'][0], staffIndex=i, staffCount=2,
                                        endMeasureIndex=1) for i in range(2)]
        tempo = expression('TEMPO_MARKING', source='printed-expression-word')
        tempo['evidence'][0]['printedText'] = 'Allegro'
        score['expressiveEvents'] = [tempo]
        root = export(p)
        self.assertEqual(['Allegro'], [w.text for w in root.iter('words')])
        self.assertEqual(1, len(root.findall('.//sound')))
        self.assertEqual(['1','2','1','2'], [w.get('number') for w in root.iter('wedge')])
