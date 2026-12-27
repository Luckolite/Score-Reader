# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Synthetic opposed piano voices sharing an eighth-note attack."""
import tempfile
import unittest
from pathlib import Path
from xml.etree import ElementTree as ET

from sheet_music_recognition.musicxml import DIVISIONS, write_musicxml


def score():
    notes, events = [], []

    def add(bar, beat, duration, step, stem, x, midi, tied=False):
        base = dict(measureIndex=bar, staffIndex=0, staffCount=2, tiedFromPrevious=tied)
        events.append(dict(base, sourceNoteIndex=len(notes), midi=midi,
                           startBeat=3 * bar + beat, durationBeats=duration))
        notes.append(dict(base, positionInMeasure=x, pageY=.5 - step * .01, staffStep=step,
                          stemDirection=stem, clefBottomDiatonic=30, beamCount=int(duration == .5),
                          unbeamedDurationBeats=duration if duration >= 1 else 0))

    add(0, 0, 2, 8, 1, .1, 77)
    add(0, 0, 2, 5, -1, .1, 72)
    add(0, 2, 1, 6, 1, .72, 74)
    add(0, 2, .5, 2, -1, .72, 67)
    add(0, 2.5, .5, 3, -1, .88, 69)
    add(1, 0, .5, 6, 1, .10, 74, True)
    for i, midi in enumerate((64, 65, 67, 69, 71, 72)):
        add(1, .5 * i, .5, i, -1, .1 + .15 * i, midi)
    add(2, 0, 2, 7, -1, .14, 76)
    add(2, 0, 2, 10, 0, .14, 81)
    add(2, 0, 2, 12, 1, .14, 84)
    add(2, 2, .5, 12, 1, .70, 84, True)
    add(2, 2, .5, 8, -1, .70, 77)
    add(2, 2.5, .5, 9, -1, .90, 79)
    rest = dict(measureIndex=2, staffIndex=0, staffCount=2, positionInMeasure=.9,
                pageY=.38, pageHeight=.03, durationBeats=.5)
    return dict(events=events, measureBeats=[3] * 3, score=dict(notes=notes, rests=[rest]))


def export(page):
    with tempfile.TemporaryDirectory() as folder:
        path = Path(folder) / 'score.musicxml'
        write_musicxml(dict(pages=[page]), path, meter=(3, 4))
        return ET.parse(path).findall('part/measure')


class TiedVoiceTest(unittest.TestCase):
    def test_complete_lines_keep_their_voices_when_the_pulse_switches(self):
        for reversed_heads in (False, True):
            for unproved in (None, 0, 2):
                notes, events = [], []
                for bar in range(3):
                    voices = (1, -1) if reversed_heads else (-1, 1)
                    for stem in voices:
                        upper = stem == 1
                        length = 2 if upper != (bar == 1) else 1
                        for beat in range(0, 4, length):
                            owner = dict(measureIndex=bar, staffIndex=0, staffCount=1,
                                         tiedFromPrevious=bool(upper and bar and not beat))
                            notes.append(dict(owner, positionInMeasure=.1 + .2*beat,
                                              stemDirection=0 if unproved == bar else stem,
                                              staffStep=5 if upper else 0, clefBottomDiatonic=30,
                                              pageY=.3 if upper else .5, unbeamedDurationBeats=length))
                            events.append(dict(owner, sourceNoteIndex=len(notes)-1,
                                               startBeat=4*bar+beat, durationBeats=length,
                                               midi=72 if upper else 64))
                page = dict(events=events, measureBeats=[4]*3, score=dict(notes=notes))
                with self.subTest(reverse=reversed_heads, unproved=unproved), tempfile.TemporaryDirectory() as folder:
                    path = Path(folder) / 'lines.musicxml'
                    write_musicxml(dict(pages=[page]), path)
                    heads = ET.parse(path).findall('part/measure/note[pitch]')
                    self.assertEqual(18, len(heads))
                    self.assertEqual(4, sum(len(n.findall('tie')) for n in heads))
                    if unproved is None:
                        for n in heads:
                            self.assertEqual('1' if n.findtext('pitch/step') == 'C' else '2',
                                             n.findtext('voice'))
                    else:
                        # A partial reinterpretation must not invert only the
                        # middle of a tied run that lacks an established edge.
                        self.assertEqual(['2', '1', '1', '2'],
                                         [n.findtext('voice') for n in heads if n.find('tie') is not None])

    def test_opposed_ties_start_separately_only_when_both_continue(self):
        for complete in (False, True):
            notes, events = [], []
            for i, duration in enumerate((2, 2, 1, .5)):
                up = i % 2 == 0
                base = dict(measureIndex=0, staffIndex=0, staffCount=2, tiedFromPrevious=i == 2 or i == 3 and complete)
                notes.append(dict(base, positionInMeasure=.1 if i < 2 else .6, staffStep=6 if up else 2,
                                  stemDirection=1 if up else -1, beamCount=int(duration == .5)))
                events.append(dict(base, sourceNoteIndex=i, startBeat=0 if i < 2 else 2,
                                   durationBeats=duration, midi=76 if up else 69))
            bar, = export(dict(events=events, score=dict(notes=notes), measureBeats=[3]))
            self.assertEqual(4, len(bar.findall('note[pitch]')))
            self.assertEqual(0 if complete else 1, len(bar.findall('note/chord')))
            if complete:
                voices = {n.findtext('voice') for n in bar.findall('note[tie]')}
                self.assertEqual(2, len(voices))
                for voice in voices:
                    self.assertEqual(['start', 'stop'], [n.find('tie').get('type')
                                     for n in bar.findall('note[tie]') if n.findtext('voice') == voice])

    def test_tied_attack_keeps_the_releasing_voice_in_an_empty_bar(self):
        page = score()
        page['events'] = page['events'][:6]
        page['score']['notes'] = page['score']['notes'][:6]
        page['score']['rests'] = []
        page['measureBeats'] = [3, 3]
        first, second = export(page)
        source = first.find('note[tie]')
        target = second.find('note[tie]')
        self.assertEqual('2', source.findtext('voice'))
        self.assertEqual(source.findtext('voice'), target.findtext('voice'))

    def test_tied_upper_eighth_keeps_the_moving_voice_continuous(self):
        first, second, third = export(score())
        upper = second.find("note[tie]")
        self.assertEqual(first.findtext('note[tie]/voice'), upper.findtext('voice'))
        self.assertEqual('up', upper.findtext('stem'))
        self.assertIsNone(upper.find('chord'))
        lower = [n for n in second.findall('note[pitch]') if n is not upper]
        self.assertEqual(6, len(lower))
        self.assertEqual(1, len({n.findtext('voice') for n in lower}))
        self.assertNotEqual(upper.findtext('voice'), lower[0].findtext('voice'))
        self.assertTrue(all(n.get('print-object') == 'no' for n in second.findall('note[rest]')))
        tied = third.findall('note[tie]')
        self.assertEqual(['start', 'stop'], [n.find('tie').get('type') for n in tied])
        self.assertEqual(['up', 'up'], [n.findtext('stem') for n in tied])
        rest, = third.findall('note[rest]')
        self.assertEqual('eighth', rest.findtext('type'))
        self.assertIsNotNone(rest.find('rest/display-step'))
        self.assertNotEqual('no', rest.get('print-object'))
        self.assertEqual({rest.findtext('voice')}, {n.findtext('voice') for n in tied})
        self.assertEqual(1, len(third.findall('note/chord')))
        for bar in (second, third):
            lengths = {}
            for note in bar.findall('note'):
                if note.find('chord') is None:
                    voice = note.findtext('voice')
                    lengths[voice] = lengths.get(voice, 0) + int(note.findtext('duration'))
            self.assertEqual([3 * DIVISIONS] * 2, list(lengths.values()))

    def test_unproven_owners_keep_the_chord(self):
        for change in (dict(tiedFromPrevious=False), dict(stemDirection=-1),
                       dict(crossStaffBeam=True), dict(positionInMeasure=.25)):
            with self.subTest(change=change):
                page = score()
                page['score']['notes'][5].update(change)
                bar = export(page)[1]
                self.assertEqual(1, len(bar.findall('note/chord')))
                self.assertFalse(bar.findall('backup'))

    def test_missing_tie_or_detached_source_cannot_assign_voices(self):
        for field, value in [('tiedFromPrevious', False), ('sourceNoteIndex', 2)]:
            with self.subTest(field=field):
                page = score()
                page['events'][5][field] = value
                bar = export(page)[1]
                self.assertEqual(1, len(bar.findall('note/chord')))
                self.assertFalse(bar.findall('backup'))

    def test_incomplete_or_mixed_lower_run_cannot_split_the_chord(self):
        for change in (dict(stemDirection=1), dict(tupletDivisor=3), dict(visualSize='CUE')):
            with self.subTest(change=change):
                page = score()
                page['score']['notes'][11].update(change)
                self.assertIsNotNone(export(page)[1].find('note/chord'))
        page = score()
        page['events'][11]['durationBeats'] = .25
        self.assertIsNotNone(export(page)[1].find('note/chord'))

    def test_no_visible_rest_without_ink(self):
        page = score()
        page['score']['rests'].clear()
        bar = export(page)[2]
        self.assertTrue(all(n.get('print-object') == 'no' for n in bar.findall('note[rest]')))
