# Copyright 2027 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""The same original strings exercise PdfTextSourceTest on Java and Android."""
from contextlib import closing
from pathlib import Path
import importlib.util
import runpy
import unittest

from sheet_music_recognition.pdf_annotations import (
    _TOKEN, _direction_spans, _rhythm_words, page_words,
)


class TextLanguageTest(unittest.TestCase):
    def test_java_grammar_tracks_the_installed_python_rules(self):
        root = Path(__file__).resolve().parents[1]
        generator = runpy.run_path(str(root / 'scripts/generate_pdf_grammar.py'))
        self.assertEqual(generator['TARGET'].read_text(encoding='utf-8'), generator['render']())

    def test_beat_units_boundaries_and_dotted_values(self):
        text = 'Queen Energy Song Whole Half Theme Q... Q. E.. S W H T ♩ = 88 𝅘𝅥𝅮 = 117'
        self.assertEqual('Q. E.. S W H T ♩ = 88 𝅘𝅥𝅮 = 117'.split(), _TOKEN.findall(text))
        self.assertEqual([], _TOKEN.findall('überQ e eH ΘW T\u0301'))

    def test_mark_and_heading_spans(self):
        text = '𝅘𝅥 mfmp mpArco solo pizz. ff D‹ F#m7/C#\r\nViolin II\r\n  Freely ♩ = 60\r\nexample coffeepot'
        spans = [(text[a:b], role) for a, b, role in _direction_spans(text)]
        self.assertEqual([(v, 'mark') for v in 'mf mp mp Arco solo pizz. ff'.split()] +
                         [('D‹', 'chord'), ('F#m7/C#', 'chord'), ('Violin II', 'staff'),
                          ('Freely ♩ = 60', 'heading')], spans)

    def test_rehearsal_letter_is_not_forte_but_chord_row_is_preserved(self):
        from sheet_music_recognition.pdf_annotations import _supported_labels
        def token(text, left, top):
            return dict(text=text, left=left, right=left + .035, top=top, bottom=top + .02)
        rehearsal = token('F', .1, .3)
        loud = token('f', .15, .3)
        row = [token('F', .1, .45), token('Dm', .35, .45)]
        self.assertEqual([loud, *row], _supported_labels([rehearsal, loud, *row]))
        self.assertEqual([], _supported_labels([rehearsal, rehearsal.copy()]))

    def test_fragmented_dots_stay_on_their_own_row(self):
        boxes = [(10, 80, 20, 90), (26, 80, 27, 81), (29, 80, 31, 81),
                 (32, 40, 33, 41), (50, 80, 51, 81)]
        read = lambda: list(_rhythm_words('Q....', boxes.__getitem__, 100, 100))
        self.assertEqual(['Q..'], [word['text'] for word in read()])
        boxes[-1] = (34, 80, 35, 81)
        self.assertFalse(read(), 'ambiguous third dot')
        boxes[-1] = (29, 80, 31, 81)
        self.assertFalse(read(), 'overlapping dot identities')

    @unittest.skipUnless(importlib.util.find_spec('pypdfium2'), 'optional PDF dependency')
    def test_actual_pdfium_bounds_and_native_search(self):
        import pypdfium2 as pdf
        from test_pdf_annotations import fixture
        stream = (b'BT /F1 12 Tf 20 300 Td (Queen Energy Song Whole Half Theme) Tj ET\n'
                  b'BT /F1 12 Tf 20 250 Td (Q E S W H T Q. E.. 88) Tj ET\n'
                  b'BT /F1 12 Tf 20 200 Td (mfmp arco ff p pizz. Dm7 G7 Am F#) Tj ET\n'
                  b'BT /F1 12 Tf 20 155 Td (Violin) Tj ET\n'
                  b'BT /F1 12 Tf 20 110 Td (q e s w h t) Tj ET')
        with closing(pdf.PdfDocument(bytes(fixture(stream)))) as doc, closing(doc[0]) as page:
            tabs, directions, _ = page_words(page, None)
        rhythm = [t for t in tabs if t['text'].rstrip('.') in 'QESWHT']
        self.assertEqual('Q E S W H T Q. E..'.split(), [t['text'] for t in rhythm])
        self.assertTrue(all(.3 < t['top'] < t['bottom'] < .4 for t in rhythm))
        self.assertTrue(set('mf mp arco ff p pizz. Dm7 G7 Am F# Violin'.split())
                        <= {t['text'] for t in directions})
        self.assertEqual(1, sum(t['text'] == '88' for t in tabs))
