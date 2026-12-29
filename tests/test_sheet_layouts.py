# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from xml.etree import ElementTree as ET
from zipfile import ZipFile

from sheet_music_recognition import sheet_layouts as layouts


class SheetLayoutTests(unittest.TestCase):
    def test_guitar_reserves_strings_across_voices_and_transposes(self):
        part = ET.fromstring("""<part><measure number="1">
          <attributes><transpose><octave-change>-1</octave-change></transpose></attributes>
          <note><pitch><step>E</step><octave>5</octave></pitch><duration>2</duration></note>
          <backup><duration>2</duration></backup>
          <note><pitch><step>F</step><octave>5</octave></pitch><duration>1</duration></note>
          </measure></part>""")
        layouts._assign_frets(part)
        self.assertEqual(['2', '1'], [s.text for s in part.findall('.//string')])
        self.assertEqual(['5', '1'], [f.text for f in part.findall('.//fret')])

    def test_guitar_rejects_unplayable_notes(self):
        part = ET.fromstring("""<part><measure number="3">
          <note><pitch><step>C</step><octave>1</octave></pitch></note>
          </measure></part>""")
        with self.assertRaisesRegex(ValueError, 'measure 3'):
            layouts._assign_frets(part)

    def test_single_staff_retains_cross_staff_tie_without_merging_untied_voices(self):
        root = ET.fromstring('''<score-partwise><part id="P1"><measure number="1">
          <note><pitch><step>C</step><octave>4</octave></pitch><duration>2</duration>
            <tie type="start"/><voice>1</voice><staff>1</staff></note>
          <note><pitch><step>C</step><octave>4</octave></pitch><duration>2</duration>
            <tie type="stop"/><voice>1</voice><staff>2</staff></note>
          <backup><duration>4</duration></backup>
          <note><pitch><step>E</step><octave>4</octave></pitch><duration>2</duration>
            <voice>1</voice><staff>2</staff></note>
          </measure></part></score-partwise>''')
        layouts._single_staff(root)
        self.assertEqual(['1', '1', '2'], [n.text for n in root.findall('.//note/voice')])

    def test_single_staff_preserves_repeats_from_a_secondary_part(self):
        root = ET.fromstring('''<score-partwise>
          <part id="P1"><measure number="1"><note><rest/><duration>4</duration></note>
            <barline><bar-style>light-heavy</bar-style></barline></measure></part>
          <part id="P2"><measure number="1"><barline location="left"><repeat direction="forward"/></barline>
            <note><rest/><duration>4</duration></note>
            <barline><ending number="1" type="stop"/><repeat direction="backward" times="3"/></barline>
          </measure></part></score-partwise>''')
        layouts._single_staff(root)
        measure = root.find('part/measure')
        self.assertEqual('barline', measure[0].tag)
        self.assertEqual('forward', measure[0].find('repeat').get('direction'))
        self.assertEqual(['bar-style', 'ending', 'repeat'], [n.tag for n in measure[-1]])
        self.assertEqual('3', measure[-1].find('repeat').get('times'))

    def test_compressed_grand_staff_keeps_reused_voice_numbers_separate(self):
        data = '''<score-partwise><part id="P1"><measure number="1">
          <attributes><divisions>1</divisions><staves>2</staves></attributes>
          <note><rest/><duration>4</duration><voice>1</voice><staff>1</staff></note>
          <backup><duration>4</duration></backup>
          <note><rest/><duration>4</duration><voice>1</voice><staff>2</staff></note>
          </measure></part></score-partwise>'''
        with TemporaryDirectory() as folder:
            source, out = Path(folder) / 'input.mxl', Path(folder) / 'layout.musicxml'
            with ZipFile(source, 'w') as archive:
                archive.writestr('META-INF/container.xml',
                                 '<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container">'
                                 '<rootfiles><rootfile full-path="scores/score.xml"/>'
                                 '</rootfiles></container>')
                archive.writestr('scores/score.xml', data)
            before = source.read_bytes()
            single = ET.parse(layouts.prepare(source, out, 'single-staff'))
            self.assertEqual(['1', '2'], [n.text for n in single.findall('.//note/voice')])
            self.assertEqual([], single.findall('.//note/staff'))
            tab = ET.parse(layouts.prepare(source, out, 'guitar'))
            self.assertEqual(['TAB', 'TAB'], [n.text for n in tab.findall('.//clef/sign')])
            self.assertEqual(before, source.read_bytes())

    def test_original_normalizes_compressed_musicxml_with_an_xml_extension(self):
        with TemporaryDirectory() as folder:
            source, out = Path(folder) / 'input.xml', Path(folder) / 'layout.musicxml'
            with ZipFile(source, 'w') as archive:
                archive.writestr('META-INF/container.xml',
                                 '<container><rootfiles><rootfile full-path="score.xml"/>'
                                 '</rootfiles></container>')
                archive.writestr('score.xml', '<score-partwise><part><measure/></part></score-partwise>')
            original = source.read_bytes()
            self.assertEqual(out, layouts.prepare(source, out, 'original'))
            self.assertEqual('score-partwise', ET.parse(out).getroot().tag)
            self.assertEqual(original, source.read_bytes())

    def test_all_layouts_reject_empty_or_non_score_xml(self):
        with TemporaryDirectory() as folder:
            source, out = Path(folder) / 'input.xml', Path(folder) / 'layout.musicxml'
            for data, message in (('<score-partwise/>', 'no score measures'),
                                  ('<unrelated/>', 'score-partwise')):
                source.write_text(data, encoding='utf-8')
                for layout in layouts.LAYOUTS:
                    with self.subTest(layout=layout, data=data):
                        with self.assertRaisesRegex(ValueError, message):
                            layouts.prepare(source, out, layout)
                        self.assertFalse(out.exists())

    def test_single_staff_rejects_nonpositive_divisions_before_engraving(self):
        from contextlib import redirect_stderr
        from io import StringIO
        from unittest.mock import patch
        from sheet_music_recognition import cli, sheet_pdf

        with TemporaryDirectory() as folder:
            source = Path(folder) / 'input.musicxml'
            output = Path(folder) / 'existing.pdf'
            output.write_bytes(b'original')
            args = ['score-reader', str(source), '--sheet-pdf', str(output), '--layout', 'single-staff']
            for divisions in (0, -2):
                data = ('<score-partwise><part id="P1"><measure number="1"><attributes>'
                        f'<divisions>{divisions}</divisions></attributes>'
                        '<note><rest/><duration>1</duration></note></measure></part></score-partwise>')
                source.write_text(data, encoding='utf-8')
                with (self.subTest(divisions=divisions), patch('sys.argv', args),
                      patch.object(sheet_pdf, 'require_runtime') as runtime,
                      redirect_stderr(StringIO()) as errors):
                    with self.assertRaises(SystemExit) as failure:
                        cli.main()
                    self.assertEqual(1, failure.exception.code)
                    self.assertIn('positive divisions', errors.getvalue())
                    runtime.assert_not_called()
                    self.assertEqual(b'original', output.read_bytes())

    def test_single_staff_checks_positions_of_shared_changes(self):
        note = '<note><rest/><duration>2</duration></note>'
        attrs = '<attributes><key><fifths>1</fifths></key></attributes>'
        part = '<part><measure number="1">{}</measure></part>'
        for secondary, matches in ((note + attrs + note, True), (attrs + note + note, False)):
            root = ET.fromstring('<score-partwise>' + part.format(note + attrs + note)
                                 + part.format(secondary) + '</score-partwise>')
            if matches:
                layouts._single_staff(root)
                self.assertEqual(1, len(root.findall('part/measure/attributes/key')))
            else:
                with self.assertRaisesRegex(ValueError, 'same score positions'):
                    layouts._single_staff(root)

    def test_single_staff_keeps_secondary_instrument_definitions(self):
        root = ET.fromstring('''<score-partwise><part-list>
          <score-part id="P1"><part-name>One</part-name><score-instrument id="I1"/>
          <midi-instrument id="I1"/></score-part>
          <score-part id="P2"><part-name>Two</part-name><score-instrument id="I2"/>
          <midi-instrument id="I2"/></score-part></part-list>
          <part id="P1"><measure number="1"><note><rest/><duration>4</duration></note></measure></part>
          <part id="P2"><measure number="1"><note><rest/><duration>4</duration>
          <instrument id="I2"/></note></measure></part></score-partwise>''')
        layouts._single_staff(root)
        definition = root.find('part-list/score-part')
        self.assertEqual(['part-name', 'score-instrument', 'score-instrument', 'midi-instrument',
                          'midi-instrument'], [child.tag for child in definition])
        self.assertEqual('I2', definition.findall('score-instrument')[1].get('id'))
        self.assertEqual('I2', root.find('.//note/instrument').get('id'))

    def test_guitar_regenerates_tab_settings_without_removing_other_techniques(self):
        root = ET.fromstring('''<score-partwise><part><measure>
          <attributes><staff-details><staff-lines>4</staff-lines></staff-details></attributes>
          <note><pitch><step>B</step><octave>3</octave></pitch><duration>1</duration>
            <notations><technical><hammer-on type="start"/><string>1</string>
            <fret>12</fret></technical></notations></note>
          <attributes><staff-details><staff-lines>4</staff-lines></staff-details></attributes>
          </measure></part></score-partwise>''')
        layouts._guitar(root)
        self.assertEqual(['6'], [node.text for node in root.findall('.//staff-details/staff-lines')])
        self.assertEqual(['hammer-on', 'string', 'fret'], [node.tag for node in root.find('.//technical')])
        self.assertEqual('2', root.findtext('.//technical/string'))
        self.assertEqual('0', root.findtext('.//technical/fret'))

    def test_original_guitar_and_single_staff_preserve_input(self):
        part = '''<part id="{id}"><measure number="1">
          <attributes><divisions>1</divisions></attributes>
          <note><pitch><step>{step}</step><octave>4</octave></pitch><duration>4</duration>
          <type>whole</type></note></measure></part>'''
        data = ('<score-partwise><part-list><score-part id="P1"><part-name>One</part-name>'
                '</score-part><score-part id="P2"><part-name>Two</part-name></score-part></part-list>'
                + part.format(id='P1', step='C') + part.format(id='P2', step='E') + '</score-partwise>')
        with TemporaryDirectory() as folder:
            source, out = Path(folder) / 'input.musicxml', Path(folder) / 'layout.musicxml'
            source.write_text(data, encoding='utf-8')
            self.assertEqual(source, layouts.prepare(source, out, 'original'))
            self.assertFalse(out.exists())
            tab = ET.parse(layouts.prepare(source, out, 'guitar'))
            self.assertEqual(['TAB', 'TAB'], [clef.text for clef in tab.findall('.//clef/sign')])
            self.assertEqual(12, len(tab.findall('.//staff-tuning')))
            single = ET.parse(layouts.prepare(source, out, 'single-staff'))
            self.assertEqual(1, len(single.findall('part')))
            self.assertEqual(['1', '2'], [n.text for n in single.findall('.//note/voice')])
            self.assertEqual('4', single.findtext('.//backup/duration'))
            self.assertEqual(data, source.read_text(encoding='utf-8'))
