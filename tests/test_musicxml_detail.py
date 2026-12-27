# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

from score_reader.musicxml import write_musicxml


def page(*effects, beats=(4,), regions=()):
    events, notes = [], []
    for i, effect in enumerate(effects):
        fields = dict(measureIndex=0, staffIndex=0, staffCount=1)
        events.append(dict(fields, midi=60+i, sourceNoteIndex=i, startBeat=i, durationBeats=1,
                           guitarEffect=effect))
        notes.append(dict(fields, stemDirection=1 if i % 2 else -1))
    score = dict(notes=notes, measures=[dict(top=y, bottom=y+.1) for y in regions])
    return dict(events=events, measureBeats=list(beats), score=score)


def printed(kind, start, passes=(), end=None, text=''):
    group = 'printed-repeat:0:0:3'
    identity = f'{group}:{kind}:{start}'
    return dict(kind=kind, measureBoundary=start, details=dict(
        eventId=identity, repeatGroupId=group, totalPlays=3, printedText=text,
        passes=list(passes), end=None if end is None else dict(measureIndex=end, quarterBeatOffset=0),
        evidence=[dict(sourceId=identity, printedText=text)]))


def export(*pages):
    with tempfile.TemporaryDirectory() as folder:
        output = Path(folder)/'score.musicxml'
        write_musicxml(dict(pages=pages), output)
        return ET.parse(output).getroot()


class MusicXmlDetailTest(unittest.TestCase):
    def test_voltas_share_repeat_barlines(self):
        p = page({}, beats=(4,)*4)
        p['score']['playbackDirections'] = [
            printed(4, 0), printed(5, 3),
            printed(6, 1, (1, 2), 3, '1., 2.'), printed(6, 3, (3,), 4, '3.')]
        bars = export(p).findall('part/measure')
        self.assertEqual([('1, 2', 'start'), ('1, 2', 'stop'), ('3', 'start'), ('3', 'discontinue')],
                         [(e.get('number'), e.get('type')) for bar in bars for e in bar.iter('ending')])
        self.assertEqual('1., 2.', bars[1].findtext('barline/ending'))
        self.assertEqual(['bar-style', 'ending', 'repeat'], [n.tag for n in bars[2].find('barline')])
        self.assertEqual('barline', bars[0][0].tag)

    def test_ambiguous_ending_is_not_written(self):
        unsupported = printed(6, 0, (1,), 1)
        unsupported['details']['evidence'] = []
        for mark in (printed(6, 0, (True,), 1), printed(6, 0, (1,), 2), unsupported):
            p = page({})
            p['score']['playbackDirections'] = [mark]
            self.assertFalse(export(p).findall('.//ending'))

    def test_breaks_follow_projected_measures(self):
        p = page({}, beats=(2, 2, 4, 4), regions=(.1, .3, .3, .6))
        p['printedMeasureContinuations'] = [1]
        bars = export(p, page({})).findall('part/measure')
        self.assertEqual([None, None, {'new-system': 'yes'}, {'new-page': 'yes'}],
                         [b[0].attrib if b[0].tag == 'print' else None for b in bars])

    def test_ordinary_stems_and_invalid_ownership(self):
        p = page({}, {}, {})
        p['events'][2]['sourceNoteIndex'] = 0
        self.assertEqual(['down', 'up', None],
                         [n.findtext('stem') for n in export(p).iter('note') if n.find('pitch') is not None])

    def test_guitar_techniques(self):
        notes = export(page(dict(type='tap', palmMute=True), dict(type='harmonic'),
                            dict(type='dead'), dict(type='none', vibrato=True))).findall('.//note')
        self.assertIsNotNone(notes[0].find('notations/technical/tap'))
        self.assertEqual('P.M.', notes[0].findtext('notations/technical/other-technical'))
        self.assertIsNotNone(notes[1].find('notations/technical/harmonic'))
        self.assertEqual('x', notes[2].findtext('notehead'))
        self.assertEqual(['vibrato'], [n.text for n in notes[3].iter('other-notation')])

    def test_no_placeholder_and_exact_bend_decimal(self):
        notes = export(page(dict(type='none'), dict(type='bend_release', semitones=.000000125))).findall('.//note')
        self.assertIsNone(notes[0].find('notations'))
        self.assertEqual(['0.000000125', '-0.000000125'], [n.text for n in notes[1].iter('bend-alter')])

    def test_short_notes_and_rests_share_exact_clock(self):
        p = page({}, beats=(1,))
        p['events'][0].update(durationBeats=1/32)
        notes = export(p).findall('.//note')
        self.assertEqual('128th', notes[0].findtext('type'))
        self.assertTrue(all(n.find('type') is not None for n in notes))
        self.assertEqual(10080, sum(int(n.findtext('duration')) for n in notes))
        self.assertFalse(any(n.find('time-modification') is not None for n in notes))

    def test_explicit_128th_triplet_has_two_bracket_ends(self):
        p = page({}, {}, {}, beats=(1,))
        for i, event in enumerate(p['events']):
            event.update(startBeat=i/48, durationBeats=1/48, tupletActualNotes=3, tupletNormalNotes=2)
        root = export(p)
        self.assertEqual(['128th']*3, [n.findtext('type') for n in root.findall('.//note[pitch]')])
        self.assertEqual(['start', 'stop'], [t.get('type') for t in root.iter('tuplet')])

    def test_exact_long_values_and_short_pulses(self):
        from sheet_music_recognition.musicxml import metric_pulse, note_type, DIVISIONS
        for beats, name in [(8, 'breve'), (16, 'long'), (32, 'maxima')]:
            node = ET.Element('note')
            note_type(node, beats*DIVISIONS)
            self.assertEqual(name, node.findtext('type'))
        self.assertEqual(('128th', 1), metric_pulse(3/64))
        self.assertEqual(('64th', 0), metric_pulse(1/16))

    def test_missing_and_conflicting_stems_do_not_create_marks(self):
        p = page({}, {})
        p['events'][1]['startBeat'] = 0
        self.assertFalse(export(p).findall('.//stem'))
        p['score']['notes'][1]['stemDirection'] = 0
        self.assertEqual(['down', 'down'], [s.text for s in export(p).iter('stem')])
        for event in p['events']:
            event['durationBeats'] = 4
        self.assertFalse(export(p).findall('.//stem'))

    def test_navigation_keeps_destinations_and_outgoing_instructions_separate(self):
        p = page({}, beats=(4, 4, 4))
        p['score']['playbackDirections'] = [
            dict(kind=0, measureBoundary=0), dict(kind=1, measureBoundary=1),
            dict(kind=2, measureBoundary=2, details=dict(printedText='D.S. al Coda 2 (with repeats)')),
            dict(kind=3, measureBoundary=2), dict(kind=12, measureBoundary=3)]
        a, b, c = export(p).findall('part/measure')
        self.assertIsNotNone(a.find('direction/direction-type/segno'))
        self.assertEqual('To Coda', a.findtext('direction/direction-type/words'))
        self.assertEqual('D.S. al Coda 2 (with repeats)', b.findtext('direction/direction-type/words'))
        self.assertIsNotNone(c.find('direction/direction-type/coda'))
        self.assertEqual('Fine', c.findtext('direction/direction-type/words'))
        for bar in (a, b, c):
            words = next(d for d in bar.findall('direction') if d.find('direction-type/words') is not None)
            self.assertEqual('40320', words.findtext('offset'))
            self.assertIsNone(words.find('sound'))

    def test_terminal_destination_requires_an_adjacent_numbered_opening(self):
        import copy

        for kind, symbol in ((0, 'segno'), (3, 'coda')):
            for case in ('next', 'selected', 'restart', 'foreign', 'gap', 'duplicate', 'conflict', 'full', 'split', 'miscount'):
                with self.subTest(kind=kind, case=case):
                    pages = [page({}), page({})]
                    for i, part in enumerate(pages):
                        n = i + (2 if case == 'selected' else 0)
                        part['sourcePage'] = n + 1
                        origin = dict(documentSha256='a' * 64, rasterSha256='b' * 64,
                                      physicalPageIndex=n, physicalPageCount=5, width=800, height=1024)
                        part['score'].update(firstMeasureNumber=5+i, clockContextSource=dict(origin=origin))
                    left, right = (part['score'] for part in pages)
                    left['playbackDirections'] = [dict(kind=kind, measureBoundary=1)]
                    if case == 'restart':
                        right['firstMeasureNumber'] = 1
                    if case == 'foreign':
                        right['clockContextSource']['origin']['documentSha256'] = 'c' * 64
                    if case == 'gap':
                        pages[1]['sourcePage'] += 1
                    if case == 'duplicate':
                        right['playbackDirections'] = [dict(kind=kind, measureBoundary=0)]
                    if case == 'conflict':
                        left['playbackDirections'].append(dict(kind=3-kind, measureBoundary=1))
                    if case == 'full':
                        left['playbackDirections'].append(dict(kind=kind, measureBoundary=0,
                                                               details=dict(quarterBeatOffset=4)))
                    if case in ('split', 'miscount'):
                        pages[0].update(measureBeats=[2, 2], printedMeasureContinuations=[1])
                        left['measures'] = [dict(top=.1, bottom=.2), dict(top=.4, bottom=.5)]
                        left['playbackDirections'][0]['measureBoundary'] = 2
                        if case == 'miscount':
                            right['firstMeasureNumber'] += 1
                    before = copy.deepcopy(pages)
                    measures = export(*pages).findall('part/measure')
                    found = [(i, mark.findtext('offset')) for i, bar in enumerate(measures)
                             for mark in bar.findall('direction')
                             if mark.find('direction-type/' + symbol) is not None]
                    expected = [(1, '0')] if case in ('next', 'selected', 'duplicate', 'split') else []
                    self.assertEqual([(0, '40320')] if case == 'full' else expected, found)
                    self.assertEqual(before, pages)

    def test_navigation_in_joined_bar_uses_physical_offset_once(self):
        p = page({}, beats=(2, 2), regions=(.1, .4))
        p['printedMeasureContinuations'] = [1]
        fine = dict(kind=12, measureBoundary=1, details=dict(quarterBeatOffset=.5))
        p['score']['playbackDirections'] = [fine, fine, dict(kind=12, measureBoundary=7)]
        root = export(p)
        words = [d for d in root.iter('direction') if d.find('direction-type/words') is not None]
        self.assertEqual(['25200'], [d.findtext('offset') for d in words])

    def test_grand_staff_navigation_and_layout_are_shared(self):
        p = page({}, {}, beats=(4, 4), regions=(.1, .4))
        for rows in (p['events'], p['score']['notes']):
            for i, row in enumerate(rows):
                row.update(staffCount=2, staffIndex=i)
        p['printedGrandStaff'] = dict(staffCount=2, upperStaffIndex=0, lowerStaffIndex=1)
        p['score']['playbackDirections'] = [dict(kind=9, measureBoundary=2), printed(4, 1)]
        root = export(p)
        self.assertEqual(1, len(root.findall('part')))
        self.assertEqual(['D.C. al Fine'], [w.text for w in root.iter('words')])
        self.assertEqual(['print', 'barline', 'attributes'], [e.tag for e in root.findall('part/measure')[1][:3]])


def simile(index):
    identity = f'measure-repeat:0:{index}'
    return dict(kind=13, measureBoundary=index, details=dict(
        eventId=identity, totalPlays=1, printedText='%', quarterBeatOffset=0,
        evidence=[dict(sourceId=identity, printedText='%')]))


class MeasureRepeatTest(unittest.TestCase):
    def test_run_repeats_actual_music_and_stops_on_next_bar(self):
        p = page({}, {}, beats=(4,)*4)
        p['score']['playbackDirections'] = [simile(1), simile(2)]
        bars = export(p).findall('part/measure')
        self.assertEqual(['start', None, 'stop'],
                         [m.get('type') if (m := b.find('.//measure-repeat')) is not None else None
                          for b in bars[1:]])
        self.assertEqual('1', bars[1].findtext('attributes/measure-style/measure-repeat'))
        for b in bars[1:3]:
            self.assertEqual([ET.tostring(n) for n in bars[0].findall('note')],
                             [ET.tostring(n) for n in b.findall('note')])
        self.assertFalse(bars[3].findall('note/pitch'))

    def test_unproved_or_conflicting_simile_never_replaces_music(self):
        for issue in ('evidence', 'clock', 'attack', 'tie'):
            with self.subTest(issue=issue):
                p = page({}, {}, beats=(4, 4))
                mark = simile(1)
                p['score']['playbackDirections'] = [mark]
                if issue == 'clock':
                    p['measureBeats'][1] = 3
                elif issue == 'evidence':
                    mark['details']['evidence'] = []
                elif issue == 'attack':
                    p['events'][1].update(measureIndex=1, startBeat=4)
                else:
                    p['events'][1]['durationBeats'] = 4
                root = export(p)
                self.assertFalse(root.findall('.//measure-repeat'))
                if issue in ('attack', 'tie'):
                    self.assertIsNotNone(root.findall('part/measure')[1].find('note/pitch'))


class DetailControls(unittest.TestCase):
    def test_grace_stems_belong_to_their_own_attacks(self):
        from tests.test_musicxml_grace import document
        for after in (False, True):
            p = document(after)['pages'][0]
            for note, stem in zip(p['score']['notes'], (-1, 1, 1)):
                note['stemDirection'] = stem
            root = export(p)
            self.assertEqual(['down', 'up'], [n.findtext('stem') for n in root.findall('.//note[grace]')])
            self.assertEqual(1, len(root.findall('.//note/duration')))

    def test_return_policy_does_not_duplicate_literal_text(self):
        p = page({}, beats=(4, 4))
        p['score']['playbackDirections'] = [
            dict(kind=8, measureBoundary=1, details=dict(afterJumpRepeats='SKIP')),
            dict(kind=7, measureBoundary=2, details=dict(afterJumpRepeats='PLAY',
                                                       printedText='Da Capo (with repeats)'))]
        self.assertEqual(['D.S. (without repeats)', 'Da Capo (with repeats)'],
                         [w.text for w in export(p).iter('words')])

    def test_overlapping_endings_never_leave_an_orphan(self):
        p = page({}, beats=(4,)*4)
        p['score']['playbackDirections'] = [
            printed(6, 0, (1,), 2), printed(6, 1, (2,), 3), printed(6, 3, (3,), 4)]
        self.assertEqual([('3', 'start'), ('3', 'discontinue')],
                         [(e.get('number'), e.get('type')) for e in export(p).iter('ending')])

    def test_document_hook_evidence_overrides_final_pass_default(self):
        p = page({})
        mark = printed(6, 0, (3,), 1, '3.')
        mark['details'].update(eventId='document:printed-repeat:0:0:3:ending:0',
                               evidence=[dict(sourceId='printed-ending-span:v1:false:false:unresolved-printed-ending:0:0')])
        p['score']['playbackDirections'] = [mark]
        self.assertEqual(['start', 'stop'], [e.get('type') for e in export(p).iter('ending')])
