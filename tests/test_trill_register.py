# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
import unittest

from sheet_music_recognition.printed_tab_capo import apply_capo
from test_printed_tab_capo import page as tab_page
from test_trill_alterations import sample, upper


class TrillRegisterTest(unittest.TestCase):
    def test_capo_preserves_local_alteration_and_written_identity(self):
        for shift, profile in [(3, '0=8'), (-9, '-12=8')]:
            with self.subTest(profile=profile):
                doc = sample()
                p = doc['pages'][1]
                p['score']['expressiveEvents'] = tab_page(1, 2, 3, profile)['score']['expressiveEvents']
                for note in p['score']['notes']:
                    note['octaveShift'] = 0
                before = copy.deepcopy(doc)
                rendered = apply_capo(doc)
                self.assertEqual(61 + shift, upper(rendered))
                self.assertEqual(59 + shift, rendered['pages'][1]['events'][1]['midi'])
                self.assertEqual(before, doc)

    def test_displaced_register_is_not_a_match(self):
        doc = sample()
        p = doc['pages'][1]
        p['score']['notes'][0].update(octaveShift=1)
        p['events'][0].update(octaveShift=1, midi=73)
        self.assertEqual(60, upper(doc))

    def test_latest_same_measure_declaration_is_not_sorted_by_fifths(self):
        doc = sample()
        p = doc['pages'][1]
        p['score']['notes'][0].update(writtenAccidental=2)
        p['score']['keyChanges'] = [dict(measureIndex=0, fifths=2), dict(measureIndex=0, fifths=0)]
        self.assertEqual(60, upper(doc))

    def test_upper_flat_at_enharmonic_unison_does_not_repeat_the_principal(self):
        doc = sample()
        doc['pages'][1]['score']['notes'][1]['articulations'] |= 1 << 9
        self.assertIsNone(upper(doc))


    def test_midi_capo_trill_preserves_earlier_mark_without_octave_metadata(self):
        from pathlib import Path
        from tempfile import TemporaryDirectory
        from sheet_music_recognition.midi import write_midi
        from test_navigation_midi import note_intervals

        doc = sample()
        p = doc['pages'][1]
        p['score']['expressiveEvents'] = tab_page(1, 2, 3)['score']['expressiveEvents']
        with TemporaryDirectory() as d:
            path = Path(d) / 'trill.mid'
            write_midi(doc, path)
            pitches = {pitch for pitch, start, _ in note_intervals(path.read_bytes()) if start >= 2400}
            self.assertEqual({62, 64}, pitches)
