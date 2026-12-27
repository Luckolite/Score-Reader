# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Original four-quarter synthetic columns through actual export and Java policy."""
import copy
import struct
import unittest
import pathlib
import tempfile
import xml.etree.ElementTree as ET
from sheet_music_recognition.performance import perform_expressions
from sheet_music_recognition.musicxml import expression_direction, write_musicxml
from sheet_music_recognition.midi import performance_events

def bits(value):
    return struct.unpack('>i',struct.pack('>f',value))[0]

def word(down=True,position=.2,identity='word'):
    return dict(eventId=identity,kind='PEDAL_DOWN' if down else 'PEDAL_UP',
        start=None,end=None,scope='UNRESOLVED',staffIndex=0,staffCount=1,
        targetEventId=f'expression-column:0:0:1:{bits(position)}',strength='UNSPECIFIED',qualifierText='',
        evidence=[dict(sourceId='printed-expression-word',pageIndex=0,visualX=position,
            staffIndex=0,staffCount=1,printedText='Con pedale' if down else 'Senza pedale')])

def rail(end=.6):
    target='pedal-hooks-v1:'+':'.join(map(str,[0,0,0,0,0,1,bits(end),bits(.001),0,1]))
    return [dict(word(down,identity='rail'+str(down)),targetEventId=target,
        evidence=[dict(sourceId='printed-pedal-bracket',pageIndex=0,visualX=.1,staffIndex=0,staffCount=1,printedText='')]) for down in [True,False]]

def document(marks):
    events=[dict(startBeat=i,midi=60+i,durationBeats=1,durationFallback=False,
        tiedFromPrevious=False,staffIndex=0,staffCount=1) for i in range(4)]
    raw=[dict(measureIndex=0,positionInMeasure=p,articulations=0,staffIndex=0,staffCount=1) for p in [.2,.4,.6,.8]]
    return dict(inputName='Original literal pedal controls',pages=[dict(events=events,measureBeats=[4],totalBeats=4,
        score=dict(firstMeasureNumber=1,notes=raw,rests=[],tempoChanges=[],expressiveEvents=marks))])

def result(doc):
    return perform_expressions(doc,120)['expressivePerformance'][0]

class LiteralPedalWordTests(unittest.TestCase):

    def test_omitted_page_preserves_glyphs_without_assigning_a_pair(self):
        def symbols(second):
            pages = [document([self.glyph(down, 0)])['pages'][0] for down in (True, False)]
            pages[0]['sourcePage'], pages[1]['sourcePage'] = 1, second
            pages[1]['score']['firstMeasureNumber'] = second
            with tempfile.TemporaryDirectory() as temp:
                path = pathlib.Path(temp) / 'column.musicxml'
                write_musicxml(dict(pages=pages), path)
                root = ET.parse(path)
            return ([e.get('type') for e in root.findall('.//pedal')],
                    [e.text for e in root.findall('.//symbol')])

        self.assertEqual((['start', 'stop'], []), symbols(2))
        self.assertEqual(([], ['keyboardPedalPed', 'keyboardPedalUp']), symbols(3))

    def glyph(self, down, bar):
        return dict(word(down, identity=f'sign:{down}:{bar}'),
                    targetEventId=f'pedal-glyph-column-v1:{bar}:0:0:0:0:1',
                    evidence=[dict(sourceId='printed-pedal-glyph', pageIndex=0, visualX=.2,
                                   staffIndex=0, staffCount=1, printedText='Ped.' if down else '*')])

    def export_signs(self, marks):
        with tempfile.TemporaryDirectory() as temp:
            path = pathlib.Path(temp) / 'symbols.musicxml'
            write_musicxml(document(marks), path)
            return ET.parse(path)

    def test_signed_line_keeps_one_span_in_every_input_order(self):
        from itertools import permutations
        signs = [self.glyph(True, 0), dict(self.glyph(False, 0),
                 targetEventId=f'pedal-glyph-column-v1:0:1:{bits(.6)}:{bits(.001)}:0:1')]
        for selected in (signs, signs[:1], signs[1:]):
            for marks in permutations(rail() + selected):
                root = self.export_signs(marks)
                self.assertEqual([], root.findall('.//symbol'))
                self.assertEqual([('start', 'yes', 'yes' if signs[0] in selected else 'no'),
                                  ('stop', 'yes', 'yes' if signs[1] in selected else 'no')],
                                 [(e.get('type'), e.get('line'), e.get('sign'))
                                  for e in root.findall('.//pedal')])

    def test_sign_requires_unique_endpoint_on_same_staff_and_tick(self):
        from sheet_music_recognition.musicxml import _written_pedal_marks
        line = dict(rail()[0], staffCount=2, startTick=0)
        sign = dict(self.glyph(True, 0), staffCount=2, startTick=0)
        for extra in ([dict(sign, staffIndex=1)], [dict(sign, startTick=1)],
                      [sign, dict(sign, eventId='second')], [dict(sign, kind='PEDAL_UP')]):
            written = list(_written_pedal_marks([line] + extra))
            self.assertEqual(1 + len(extra), len(written))
            self.assertFalse(any(m.get('_signedPedalLine') for m in written))

    def test_printed_pedal_cursor_chord_backup_and_terminal_stop(self):
        from sheet_music_recognition.printed_pedal_direction import from_musicxml
        part = ET.fromstring("""<part><measure><attributes><divisions>2</divisions></attributes>
            <direction><direction-type><pedal type="sostenuto" line="yes" sign="yes"
                abbreviated="yes" number="2"/></direction-type></direction>
            <note><duration>2</duration></note><note><chord/><duration>2</duration></note>
            <direction><direction-type><pedal type="change" line="yes" number="2"/></direction-type></direction>
            <forward><duration>4</duration></forward><backup><duration>2</duration></backup>
            <direction><direction-type><pedal type="discontinue" line="yes" number="2"/></direction-type></direction>
            <direction><direction-type><pedal type="resume" line="yes" number="2"/></direction-type><offset>1</offset></direction>
            <direction><direction-type><pedal type="continue" line="yes" number="2"/></direction-type><offset>2</offset></direction>
            <direction><direction-type><pedal type="stop" number="2"/></direction-type><offset>4</offset></direction>
            </measure></part>""")
        marks = from_musicxml(part, [4])
        root = self.export_signs(list(reversed(marks)))
        nodes = root.findall('.//pedal')
        self.assertEqual(['sostenuto', 'change', 'discontinue', 'resume', 'continue', 'stop'],
                         [p.get('type') for p in nodes])
        self.assertEqual(['2'] * 6, [p.get('number') for p in nodes])
        self.assertEqual(['yes'] + [None] * 5, [p.get('abbreviated') for p in nodes])
        self.assertEqual([0, 10080, 20160, 25200, 30240, 40320],
                         [int(d.findtext('offset', '0')) for d in root.findall('.//direction')
                          if d.find('direction-type/pedal') is not None])
        self.assertEqual([], root.findall('.//sound[@damper-pedal]'))
        marks[0]['evidence'][0]['staffIndex'] = 1
        with self.assertRaises(ValueError):
            self.export_signs(marks)

    def test_pedal_source_needs_valid_staff_clock_and_style(self):
        from sheet_music_recognition.printed_pedal_direction import from_musicxml
        for attrs in ('type="change"', 'type="start" number="17"', 'type="other"',
                      'type="stop" abbreviated="yes"', 'type="start" line="maybe"'):
            part = ET.fromstring(f'<part><measure><attributes><divisions>1</divisions></attributes>'
                                 f'<direction><direction-type><pedal {attrs}/></direction-type>'
                                 '</direction></measure></part>')
            with self.assertRaises(ValueError):
                from_musicxml(part, [4])

    def test_optical_path_requires_every_final_column(self):
        path = dict(word(), kind='UNRESOLVED_DIRECTION',
                    targetEventId='pedal-path-v1:0;0;1',
                    qualifierText=f'start:1:100:0:0:0;change:1:100:1:{bits(.6)}:{bits(.001)};stop:1:100:0:0:0',
                    evidence=[dict(sourceId='printed-pedal-path-v1', pageIndex=0, visualX=x,
                                   staffIndex=0, staffCount=1, printedText='') for x in (.1,.6,.9)])
        root = self.export_signs([path])
        self.assertEqual(['start', 'change', 'stop'], [p.get('type') for p in root.findall('.//pedal')])
        self.assertEqual([0, 20160, 40320], [int(d.findtext('offset', '0')) for d in root.findall('.//direction')
                                          if d.find('direction-type/pedal') is not None])
        path['qualifierText'] = path['qualifierText'].replace(str(bits(.6)), str(bits(.53)))
        self.assertEqual([], self.export_signs([path]).findall('.//pedal'))

    def test_isolated_sign_does_not_invent_a_line(self):
        for down, expected in ((True, 'keyboardPedalPed'), (False, 'keyboardPedalUp')):
            root = self.export_signs([self.glyph(down, 0)])
            self.assertEqual([], root.findall('.//pedal'))
            self.assertEqual(expected, root.findtext('.//direction-type/symbol'))

    def test_printed_pair_keeps_symbols_and_terminal_release(self):
        marks = [self.glyph(False, 1), self.glyph(True, 0)]
        root = self.export_signs(marks)
        self.assertEqual([('start', 'yes', 'no'), ('stop', 'yes', 'no')],
                         [(e.get('type'), e.get('sign'), e.get('line')) for e in root.findall('.//pedal')])

    def test_only_duplicate_pedal_word_is_removed(self):
        for label in ('Ped', 'Ped.', 'Con pedale'):
            cue = word()
            cue['evidence'][0]['printedText'] = label
            root = self.export_signs([cue, self.glyph(True, 0)])
            self.assertEqual('keyboardPedalPed', root.findtext('.//symbol'))
            self.assertEqual([label] if label == 'Con pedale' else [],
                             [e.text for e in root.findall('.//words')])

    def test_literal_down_exports_words_without_inventing_bracket(self):
        root=ET.Element('measure');expression_direction(root,word(),0)
        self.assertEqual(['Con pedale'],[e.text for e in root.findall('.//words')]);self.assertEqual([],root.findall('.//pedal'))
        self.assertEqual('below',root.find('direction').get('placement'))

    def test_literal_release_preserves_full_phrase_and_offset(self):
        root=ET.Element('measure');expression_direction(root,word(False,.6),20160)
        self.assertEqual('Senza pedale',root.find('.//words').text);self.assertEqual('20160',root.find('.//offset').text)
        self.assertEqual([],root.findall('.//pedal'))

    def test_existing_bracket_keeps_bracket_notation(self):
        root=ET.Element('measure')
        for mark in rail():expression_direction(root,mark,0)
        self.assertEqual(['start','stop'],[e.get('type') for e in root.findall('.//pedal')]);self.assertEqual([],root.findall('.//words'))

    def test_literal_pair_has_finite_part_pedal_span(self):
        spans=result(document([word(),word(False,.6,'release')]))['pedalSpans']
        self.assertEqual(1,len(spans));self.assertEqual(0,spans[0]['startBeat']);self.assertEqual(2,spans[0]['endBeat'])

    def test_literal_down_cannot_guess_missing_release(self):
        proof=result(document([word()]));self.assertEqual([],proof['pedalSpans'])
        self.assertTrue(any('missing pedal release' in s for s in proof['diagnostics']))

    def test_literal_word_corroborates_finite_bracket_in_both_orders(self):
        for marks in [[word(),*rail()],[*rail(),word()]]:
            spans=result(document(marks))['pedalSpans'];self.assertEqual(1,len(spans));self.assertEqual(2,spans[0]['endBeat'])
            self.assertIn('railTrue',spans[0]['sourceId'])

    def test_later_down_does_not_extend_bracket(self):
        self.assertEqual([],result(document([*rail(),word(True,.4,'later')]))['pedalSpans'])

    def test_cached_anchor_does_not_survive_missing_column(self):
        cue=word(True,.3);cue.update(start=dict(measureIndex=0,quarterBeatOffset=0),scope='PART')
        self.assertEqual([],result(document([cue,word(False,.6,'release')]))['pedalSpans'])

    def test_cached_anchor_does_not_survive_duration_fallback(self):
        cue=word();cue.update(start=dict(measureIndex=0,quarterBeatOffset=0),scope='PART')
        doc=document([cue,word(False,.6,'release')]);doc['pages'][0]['events'][0]['durationFallback']=True
        self.assertEqual([],result(doc)['pedalSpans'])

    def test_realized_document_does_not_mutate_written_input(self):
        doc=document([word(),word(False,.6,'release')]);before=copy.deepcopy(doc)
        played=perform_expressions(doc,120);self.assertEqual(before,doc)
        self.assertEqual([60,61,62,63],[n['midi'] for n in played['pages'][0]['events']])

    def test_midi_has_finite_pedal_controls_without_note_clock_change(self):
        doc=document([word(),word(False,.6,'release')]);_,messages,_=performance_events(doc,120)
        controls=[(tick,m[2]) for tick,_,m in messages if m[0]&0xf0==0xb0 and m[1]==64]
        self.assertEqual([(0,127),(960,0)],controls)
        notes=lambda rows:[(tick,m) for tick,_,m in rows if m[0]&0xf0 in (0x80,0x90)]
        self.assertEqual(notes(performance_events(document([]),120)[1]),notes(messages))

    def xml(self,doc):
        with tempfile.TemporaryDirectory() as tmp:
            path=pathlib.Path(tmp)/'score.musicxml';write_musicxml(doc,path);return ET.parse(path)

    def test_full_musicxml_retains_both_literal_cues_and_all_four_notes(self):
        root=self.xml(document([word(),word(False,.6,'release')]))
        self.assertEqual(['Con pedale','Senza pedale'],[e.text for e in root.findall('.//words')])
        self.assertEqual([],root.findall('.//pedal'));self.assertEqual(4,len(root.findall('.//note/pitch')))

    def test_full_musicxml_drops_cached_cue_without_written_column(self):
        cue=word(True,.3);cue.update(start=dict(measureIndex=0,quarterBeatOffset=0),scope='PART')
        root=self.xml(document([cue]));self.assertEqual([],root.findall('.//words'));self.assertEqual([],root.findall('.//pedal'))

    def test_full_musicxml_drops_cached_cue_when_duration_is_unproved(self):
        cue=word();cue.update(start=dict(measureIndex=0,quarterBeatOffset=0),scope='PART')
        doc=document([cue]);doc['pages'][0]['events'][0]['durationFallback']=True
        self.assertEqual([],self.xml(doc).findall('.//words'))

    def test_cue_cannot_capture_a_different_staff_lane_from_its_target(self):
        cues=[word(),word(False,.6,'release')]
        for cue in cues:
            cue.update(staffIndex=1,staffCount=2)
            cue['evidence'][0].update(staffIndex=1,staffCount=2)
        self.assertEqual([],result(document(cues))['pedalSpans'])
        self.assertEqual([],self.xml(document(cues)).findall('.//words'))

    def test_overflowed_column_bits_cannot_wrap_onto_a_real_attack(self):
        cues=[word(),word(False,.6,'release')]
        for cue in cues:
            fields=cue['targetEventId'].split(':');fields[-1]=str(int(fields[-1])+(1<<32));cue['targetEventId']=':'.join(fields)
        self.assertEqual([],result(document(cues))['pedalSpans'])

    def test_nonfinite_column_does_not_retain_cached_anchor(self):
        cue=word();cue.update(targetEventId=f'expression-column:0:0:1:{bits(float("nan"))}',start=dict(measureIndex=0,quarterBeatOffset=0),scope='PART')
        self.assertEqual([],result(document([cue,word(False,.6,'release')]))['pedalSpans'])

    def test_malformed_column_does_not_retain_cached_anchor(self):
        cue=word();cue.update(targetEventId='expression-column:not:a:column',start=dict(measureIndex=0,quarterBeatOffset=0),scope='PART')
        self.assertEqual([],result(document([cue,word(False,.6,'release')]))['pedalSpans'])

if __name__=='__main__':unittest.main()
