# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
import tempfile
import unittest
from pathlib import Path
import xml.etree.ElementTree as ET
from sheet_music_recognition.boundary_ties import resolve_boundary_ties
from sheet_music_recognition.midi import write_midi
from sheet_music_recognition.musicxml import DIVISIONS, write_musicxml
from test_navigation_midi import note_intervals


def document():
    pages = []
    for page, flags in ((1, 8), (2, 2)):
        event = dict(midi=60, boundaryPitch=28, boundaryAccidental=2,
                     boundaryTies=flags, sourceNoteIndex=0, staffIndex=0, staffCount=1,
                     startBeat=0, durationBeats=4, tiedFromPrevious=False)
        pages.append(dict(sourcePage=page, events=[event], totalBeats=4, measureBeats=[4],
                          score=dict(tempoChanges=[], notes=[dict(tiedFromPrevious=False, writtenAccidental=2)])))
    return dict(pages=pages)


class BoundaryTieTests(unittest.TestCase):
    @staticmethod
    def braced_pair():
        doc = document()
        for i, page in enumerate(doc['pages']):
            region = dict(left=.1, right=.95, top=.1, bottom=.35)
            count, hand = 2 + i, i
            event = page['events'][0]
            event.update(staffCount=count, staffIndex=hand, measureIndex=0,
                         startBeat=3 if i == 0 else 0, durationBeats=1)
            note = dict(staffCount=count, staffIndex=hand, measureIndex=0, pageY=.21,
                        writtenAccidental=2, clefBottomDiatonic=30, staffStep=-2,
                        tiedFromPrevious=False, boundaryTies=event['boundaryTies'])
            origin = dict(documentSha256='a' * 64, physicalPageIndex=i, physicalPageCount=2,
                          width=601, height=893, rasterSha256=str(i + 1) * 64)
            page['score'].update(measures=[region], notes=[note], firstMeasureNumber=i + 1,
                                 clockContextSource=dict(origin=origin))
            bounds = list(region.values())
            page['printedSystemBraces'] = [dict(firstMeasureIndex=0, measureCount=1,
                staffCount=count, openingBounds=bounds, closingBounds=list(bounds))]
        return doc

    def assert_braced_tie(self, tree):
        voice, piano = tree.findall('part')
        self.assertEqual(['start', 'stop'], [mark.get('type') for mark in tree.findall('.//tie')])
        self.assertEqual(['start', 'stop'], [
            mark.get('type') for mark in piano.findall("measure/note[staff='1']/tie")])
        self.assertEqual([3 * DIVISIONS, DIVISIONS], [
            int(e.text) for e in piano.findall("measure[1]/note[staff='1']/duration")])
        for part, selector in ((voice, 'note'), (piano, "note[staff='2']")):
            for measure in part.findall('measure'):
                rest, = measure.findall(selector)
                self.assertEqual('yes', rest.find('rest').get('measure'))
                self.assertEqual(4 * DIVISIONS, int(rest.findtext('duration')))

    def test_independent_page_shoulders_follow_the_braced_piano_hand(self):
        doc = self.braced_pair()
        resolved = resolve_boundary_ties(doc)
        self.assertTrue(resolved['pages'][1]['events'][0]['tiedFromPrevious'])
        self.assertEqual(resolved, resolve_boundary_ties(resolved))
        with tempfile.TemporaryDirectory() as folder:
            midi = Path(folder) / 'seam.mid'
            xml = Path(folder) / 'seam.musicxml'
            write_midi(doc, midi)
            write_musicxml(doc, xml)
            self.assertEqual([(60, 1440, 2400)], note_intervals(midi.read_bytes()))
            tree = ET.parse(xml)
            self.assert_braced_tie(tree)
        for variation in ('missing-brace', 'singer', 'foreign-page', 'missing-shoulder'):
            rival = copy.deepcopy(doc)
            page = rival['pages'][1]
            if variation == 'missing-brace':
                del page['printedSystemBraces']
            elif variation == 'singer':
                page['events'][0]['staffIndex'] = page['score']['notes'][0]['staffIndex'] = 0
            elif variation == 'foreign-page':
                page['score']['clockContextSource']['origin']['documentSha256'] = 'b' * 64
            else:
                page['events'][0]['boundaryTies'] = page['score']['notes'][0]['boundaryTies'] = 0
            with self.subTest(variation=variation):
                self.assertFalse(resolve_boundary_ties(rival)['pages'][1]['events'][0]['tiedFromPrevious'])

    def test_verified_page_tie_keeps_the_written_barline_without_rewriting_the_source(self):
        doc = self.braced_pair()
        page = doc['pages'][0]
        event = page['events'][0]
        page['score']['notes'][0]['positionInMeasure'] = .8231405
        event.update(startBeat=3.25, durationFallback=False,
                     writtenPlacement=dict(onsetBeats=3.25, durationBeats=1, principalIndex=-1),
                     bracedClosingAttack=dict(sourceOnsetBeats=3.25, onsetBeats=3., durationBeats=1,
                                              retainedWritten=True))
        before = copy.deepcopy(doc)
        resolved = resolve_boundary_ties(doc, align_braced_clock=True)
        self.assertEqual(3., resolved['pages'][0]['events'][0]['writtenPlacement']['onsetBeats'])
        self.assertEqual([4], resolved['pages'][0]['measureBeats'])
        self.assertEqual(before, doc)
        with tempfile.TemporaryDirectory() as folder:
            midi = Path(folder) / 'seam.mid'
            xml = Path(folder) / 'seam.musicxml'
            write_midi(doc, midi)
            write_musicxml(doc, xml)
            self.assertEqual([(60, 1440, 2400)], note_intervals(midi.read_bytes()))
            tree = ET.parse(xml)
            self.assert_braced_tie(tree)

        for variation in ('stale-clock', 'no-candidate', 'no-shoulder', 'no-brace'):
            with self.subTest(variation=variation):
                rival = copy.deepcopy(doc)
                rival_event = rival['pages'][0]['events'][0]
                following = rival['pages'][1]
                if variation == 'stale-clock':
                    rival_event['writtenPlacement']['onsetBeats'] = 3.125
                elif variation == 'no-candidate':
                    del rival_event['bracedClosingAttack']
                elif variation == 'no-shoulder':
                    following['events'][0]['boundaryTies'] = following['score']['notes'][0]['boundaryTies'] = 0
                else:
                    del following['printedSystemBraces']
                unchanged = resolve_boundary_ties(rival, align_braced_clock=True)
                self.assertEqual(3.25, unchanged['pages'][0]['events'][0]['startBeat'])

    def test_regrouped_page_uses_explicit_source_permutation_in_both_exports(self):
        import xml.etree.ElementTree as ET
        from sheet_music_recognition.musicxml import write_musicxml

        for reverse in (1, 2, 3):
            with self.subTest(reverse=reverse), tempfile.TemporaryDirectory() as folder:
                doc = self.two_staff_page_pair()
                for i, page in enumerate(doc['pages']):
                    if reverse & (1 << i):
                        page['events'].reverse()
                snapshot = copy.deepcopy(doc)
                result = resolve_boundary_ties(doc)
                self.assertEqual(result, resolve_boundary_ties(result))
                for page, prior in zip(result['pages'], snapshot['pages']):
                    self.assertEqual([e['sourceNoteIndex'] for e in prior['events']],
                                     [e['sourceNoteIndex'] for e in page['events']])
                self.assertEqual([True, False], [n['tiedFromPrevious']
                                                  for n in result['pages'][1]['score']['notes']])
                xml = Path(folder) / 'ordered.musicxml'
                mid = Path(folder) / 'ordered.mid'
                write_musicxml(doc, xml)
                write_midi(doc, mid)
                self.assertEqual(['start', 'stop'], [z.get('type') for z in ET.parse(xml).findall('.//tie')])
                self.assertEqual([(60, 0, 3840), (72, 0, 1920), (72, 1920, 3840)],
                                 note_intervals(mid.read_bytes()))
                self.assertEqual(snapshot, doc)

    @staticmethod
    def two_staff_page_pair():
        doc = document()
        for page in doc['pages']:
            e = page['events'][0]
            e.update(staffCount=2, measureIndex=0)
            page['events'].append(dict(e, sourceNoteIndex=1, staffIndex=1, midi=72,
                                       boundaryPitch=35, boundaryTies=0))
            page['score']['notes'] = [dict(staffCount=2, staffIndex=i, measureIndex=0,
                                            writtenAccidental=2, clefBottomDiatonic=30,
                                            staffStep=7*i-2, tiedFromPrevious=False,
                                            boundaryTies=event['boundaryTies'])
                                      for i, event in enumerate(page['events'])]
        return doc

    def test_conflicting_owner_is_not_repaired_by_event_order(self):
        for side in (0, 1):
            for issue in ('duplicate', 'missing', 'measure', 'staff', 'swapped', 'untyped'):
                for reverse in (False, True):
                    with self.subTest(side=side, issue=issue, reverse=reverse):
                        doc = self.two_staff_page_pair()
                        events = doc['pages'][side]['events']
                        if issue == 'duplicate':
                            events[1]['sourceNoteIndex'] = 0
                        if issue == 'missing':
                            del events[0]['sourceNoteIndex']
                        if issue == 'measure':
                            events[0]['measureIndex'] = 1
                        if issue == 'staff':
                            events[0]['staffIndex'] = 1
                        if issue == 'swapped':
                            events[0]['sourceNoteIndex'], events[1]['sourceNoteIndex'] = 1, 0
                        if issue == 'untyped':
                            events[0]['sourceNoteIndex'] = False
                        if reverse:
                            events.reverse()
                        result = resolve_boundary_ties(doc)
                        self.assertFalse(any(e['tiedFromPrevious'] for e in result['pages'][1]['events']))

    def test_both_shoulders_resolve_without_mutating_input(self):
        original = document()
        snapshot = copy.deepcopy(original)
        result = resolve_boundary_ties(original)
        self.assertTrue(result['pages'][1]['events'][0]['tiedFromPrevious'])
        self.assertTrue(result['pages'][1]['score']['notes'][0]['tiedFromPrevious'])
        self.assertEqual(original, snapshot)

    def test_required_evidence_cannot_be_replaced_by_equal_pitch(self):
        for field, value in [('boundaryTies', 0), ('boundaryTies', 1),
                             ('boundaryPitch', 29), ('staffIndex', 1), ('staffCount', 2),
                             ('startBeat', .5)]:
            with self.subTest(field=field, value=value):
                doc = document()
                doc['pages'][1]['events'][0][field] = value
                self.assertFalse(resolve_boundary_ties(doc)['pages'][1]['events'][0]['tiedFromPrevious'])

    def test_explicit_extension_moves_the_tie_seam_without_retiming_source(self):
        for held in (True, False):
            with self.subTest(held=held), tempfile.TemporaryDirectory() as folder:
                doc = document()
                left, right = doc['pages']
                event = left['events'][0]
                note = left['score']['notes'][0]
                event.update(measureIndex=0, midi=61, boundaryAccidental=1,
                             durationBeats=4.5 if held else 4)
                note.update(measureIndex=0, staffIndex=0, staffCount=1, writtenAccidental=1)
                if not held:
                    left['events'].append(dict(event, midi=67, sourceNoteIndex=1,
                                               durationBeats=4.5, boundaryTies=0))
                    left['score']['notes'].append(dict(note, writtenAccidental=2))
                before = copy.deepcopy(doc)
                resolved = resolve_boundary_ties(doc)
                self.assertEqual(left, resolved['pages'][0])
                self.assertEqual(held, resolved['pages'][1]['events'][0]['tiedFromPrevious'])
                self.assertEqual(resolved, resolve_boundary_ties(resolved))
                midi, xml = Path(folder)/'out.mid', Path(folder)/'out.musicxml'
                write_midi(resolved, midi)
                write_musicxml(resolved, xml)
                attacks = sorted(note_intervals(midi.read_bytes()))
                expected = [(61, 0, 4080)] if held else [(60, 2160, 4080), (61, 0, 1920), (67, 0, 2160)]
                self.assertEqual(expected, attacks)
                measures = ET.parse(xml).findall('part/measure')
                self.assertEqual(['stop'] if held else [],
                                 [t.get('type') for t in measures[1].findall('note/tie')])
                self.assertEqual(before, doc)

    def test_ambiguous_or_incomplete_extension_cannot_bind_a_new_owner(self):
        for row in (dict(durationBeats=1), dict(startBeat=None, durationBeats=1),
                    dict(startBeat=0, durationBeats=1, sourceNoteIndex=0)):
            with self.subTest(row=row):
                doc = document()
                left = doc['pages'][0]
                left['events'][0].update(measureIndex=0, durationBeats=4.5)
                left['score']['notes'][0]['measureIndex'] = 0
                left['events'].append(row)
                self.assertFalse(resolve_boundary_ties(doc)['pages'][1]['events'][0]['tiedFromPrevious'])

    def test_gap_after_outgoing_note_prevents_tie(self):
        doc = document()
        doc['pages'][0]['events'][0]['durationBeats'] = 3
        self.assertFalse(resolve_boundary_ties(doc)['pages'][1]['events'][0]['tiedFromPrevious'])

    def test_skipped_source_page_prevents_tie(self):
        doc = document()
        doc['pages'][1]['sourcePage'] = 3
        self.assertFalse(resolve_boundary_ties(doc)['pages'][1]['events'][0]['tiedFromPrevious'])

    def test_explicit_pitch_contradiction_prevents_tie(self):
        doc = document()
        doc['pages'][1]['events'][0].update(midi=61, boundaryAccidental=1)
        self.assertFalse(resolve_boundary_ties(doc)['pages'][1]['events'][0]['tiedFromPrevious'])

    def test_unmarked_note_keeps_tied_pitch_across_key_change(self):
        doc = document()
        doc['pages'][0]['events'][0]['midi'] = 61
        result = resolve_boundary_ties(doc)
        self.assertEqual(61, result['pages'][1]['events'][0]['midi'])
        self.assertEqual(1, result['pages'][1]['score']['notes'][0]['writtenAccidental'])
        self.assertEqual(result, resolve_boundary_ties(result))


    def test_harmonic_tie_carries_the_written_accidental_instead_of_the_partial(self):
        doc = document()
        before, after = [p['events'][0] for p in doc['pages']]
        before.update(midi=85, writtenMidi=61, boundaryAccidental=1)
        after.update(midi=84, writtenMidi=60)
        for page in doc['pages']:
            page['score']['notes'][0]['harmonicSemitones'] = 24
        result = resolve_boundary_ties(doc)
        current = result['pages'][1]
        self.assertEqual(85, current['events'][0]['midi'])
        self.assertEqual(61, current['events'][0]['writtenMidi'])
        self.assertEqual(1, current['score']['notes'][0]['writtenAccidental'])
        self.assertEqual(24, current['score']['notes'][0]['harmonicSemitones'])
        self.assertEqual(result, resolve_boundary_ties(result))

    def test_harmonic_and_ordinary_notes_cannot_share_the_boundary_tie(self):
        doc = document()
        after = doc['pages'][1]['events'][0]
        after.update(midi=84, writtenMidi=60)
        self.assertEqual(doc, resolve_boundary_ties(doc))

    def test_midi_and_musicxml_exports_use_resolved_ties(self):
        with tempfile.TemporaryDirectory() as folder:
            midi, xml = Path(folder)/'test.mid', Path(folder)/'test.musicxml'
            write_midi(document(), midi)
            write_musicxml(document(), xml)
            self.assertEqual(1, midi.read_bytes().count(bytes((0x90, 60))))
            self.assertEqual(['start', 'stop'], [n.attrib['type'] for n in ET.parse(xml).findall('.//tie')])

    def test_discontinuous_pages_export_two_attacks_and_no_tie(self):
        for physical, printed in ((2, 1), (3, 3)):
            with self.subTest(physical=physical, printed=printed):
                doc = document()
                doc['pages'][0]['score']['firstMeasureNumber'] = 1
                doc['pages'][1]['sourcePage'] = physical
                doc['pages'][1]['score']['firstMeasureNumber'] = printed
                with tempfile.TemporaryDirectory() as folder:
                    midi, xml = Path(folder)/'test.mid', Path(folder)/'test.musicxml'
                    write_midi(doc, midi)
                    write_musicxml(doc, xml)
                    self.assertEqual([(60, 0, 1920), (60, 1920, 3840)], note_intervals(midi.read_bytes()))
                    self.assertEqual([], ET.parse(xml).findall('.//tie'))

    def test_numbered_continuation_retains_tie(self):
        doc = document()
        for start, page in enumerate(doc['pages'], 1):
            page['score']['firstMeasureNumber'] = start
        self.assertTrue(resolve_boundary_ties(doc)['pages'][1]['events'][0]['tiedFromPrevious'])

    def test_following_printed_number_can_identify_an_unnumbered_restart(self):
        doc = document()
        doc['pages'][0]['score']['firstMeasureNumber'] = 12
        doc['pages'].append(dict(sourcePage=3, events=[], measureBeats=[4], totalBeats=4,
                                 score=dict(firstMeasureNumber=3)))
        self.assertFalse(resolve_boundary_ties(doc)['pages'][1]['events'][0]['tiedFromPrevious'])

    def test_ambiguous_predecessors_preserve_the_incoming_pitch_in_either_order(self):
        doc = document()
        outgoing = doc['pages'][0]['events']
        outgoing.append(dict(outgoing[0], midi=61))
        for _ in range(2):
            result = resolve_boundary_ties(doc)['pages'][1]['events'][0]
            self.assertEqual(60, result['midi'])
            self.assertFalse(result['tiedFromPrevious'])
            outgoing.reverse()

    def test_one_predecessor_cannot_join_two_incoming_notes(self):
        doc = document()
        incoming = doc['pages'][1]['events']
        incoming.append(dict(incoming[0], sourceNoteIndex=1))
        events = resolve_boundary_ties(doc)['pages'][1]['events']
        self.assertEqual([False, False], [event['tiedFromPrevious'] for event in events])
