# Copyright 2027 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""A synthetic bar matrix through both production source-clock APIs."""
import copy
import math
from pathlib import Path
import struct
import subprocess
import sys
import unittest

from sheet_music_recognition import source_tempo_clock as clock
from sheet_music_recognition.runtime import java_executable
from test_source_tempo_clock import document

ROOT = Path(__file__).resolve().parents[1]
JAR = Path(clock.__file__).with_name('score-reader-core.jar')
PROBE = Path(__file__).with_name('fixtures') / 'SourceTempoProbe.java'


def bits(value):
    return struct.unpack('>i', struct.pack('>f', value))[0]


def placement(at):
    return dict(onsetBeats=at, durationBeats=1, principalIndex=-1, ordinal=-1,
                afterGrace=False, stealPercent=0)


def fixture(name):
    """Give retained and printed clocks distinct values so either misbinding is visible."""
    page = document()['pages'][0]
    score = page['score']
    note, event = score['notes'][0], page['events'][0]
    mark, tempo = score['expressiveEvents'][0], score['tempoChanges'][0]
    edge = name in ('edge', 'outside')
    beats, anchor, p = (3, .25, .072916664) if edge else (4, 1.5, .374)
    if name == 'outside':
        anchor = math.nextafter(anchor, math.inf)
    bar = int(name == 'tie')
    other = bar if name in ('conflict', 'retained-chord') else 1 - bar
    page.update(measureBeats=[beats, beats], totalBeats=beats * 2)
    score['measures'].append(dict(left=.2, right=.8, top=.55, bottom=.8))
    score['rests'] = [dict(measureIndex=bar, positionInMeasure=.08, durationBeats=.25,
                           pageY=.3, pageHeight=.02, staffIndex=0, staffCount=1)]
    target, head = {'include-limit': (.031, .049), 'exclude-limit': (.55, .568)}.get(name, (.46, .46))
    note.update(measureIndex=bar, positionInMeasure=head, leadingRestBeats=anchor, tiedFromPrevious=bool(bar))
    event.update(measureIndex=bar, startBeat=bar * beats + anchor, tiedFromPrevious=bool(bar))
    score['notes'].append(dict(note, measureIndex=other, staffStep=2, positionInMeasure=.46))
    page['events'].append(dict(event, sourceNoteIndex=1, measureIndex=other, startBeat=other * beats + anchor))
    if name != 'ordinary':
        event['writtenPlacement'] = placement(2)
        page['events'][1]['writtenPlacement'] = placement(2.25 if name == 'conflict' else 2)

    def caption(owner, raw=False):
        return dict(mark, scope='UNRESOLVED', eventId=f'caption-{owner}',
                    targetEventId=f'expression-column:{owner}:0:1:{bits(target)}',
                    start=None if raw else dict(measureIndex=owner, quarterBeatOffset=anchor))

    mark['evidence'][0]['visualX'] = .2 + p * .6
    owner = 1 if name == 'other-bar' else bar
    score['expressiveEvents'] = [] if name == 'silent' else [caption(owner, name == 'raw')]
    if name == 'ambiguous':
        score['expressiveEvents'].append(dict(caption(bar), eventId='other'))
    if name in ('conflicting-bars', 'same-x'):
        score['expressiveEvents'].append(caption(1, name == 'conflicting-bars'))
    tempo.update(measureIndex=bar, positionInMeasure=p)
    if name == 'order':
        score['tempoChanges'][:0] = [dict(measureIndex=m, positionInMeasure=q, bpm=bpm, beatUnit=1)
                                     for m, q, bpm in ((1, 0, 122), (0, 1, 100))]
    if name == 'duplicate':
        score['tempoChanges'].append(dict(tempo, bpm=97, beatUnit=1))
    if name == 'same-x':
        score['tempoChanges'].append(dict(tempo, measureIndex=1, bpm=101, beatUnit=1))
    return page, tempo


class SourceTempoParityTests(unittest.TestCase):
    def test_generated_java_rules_match_python(self):
        subprocess.run([sys.executable, str(ROOT / 'scripts/generate_source_tempo_clock.py'), '--check'],
                       check=True, timeout=30)

    def test_guide_and_saved_json_use_identical_clocks(self):
        probe = subprocess.run([java_executable(), '-XX:ActiveProcessorCount=2', '-cp', str(JAR), str(PROBE)],
                               text=True, capture_output=True, timeout=60)
        self.assertEqual(0, probe.returncode, probe.stderr)
        cases = probe.stdout.splitlines()
        self.assertEqual(16, len(cases))
        for case in cases:
            name, expected, *changes = case.split()
            with self.subTest(case=name):
                page, tempo = fixture(name)
                before = copy.deepcopy(page)
                at = clock.onset(page, tempo)
                self.assertEqual(float(expected), -1 if at is None else at)
                actual = [f"{c['measureIndex']}:{bits(c['positionInMeasure'])}:"
                          f"{float(c['bpm'])}:{float(c['beatUnit'])}" for c in clock.rhythmic_changes(page)]
                self.assertEqual(changes, actual)
                self.assertEqual(before, page)

    def test_raw_caption_uses_the_verified_principal_before_grace_steal(self):
        from test_musicxml_grace import document as grace_document
        page = document()['pages'][0]
        score = page['score']
        tempo = score['tempoChanges'][0]
        score['expressiveEvents'][0].update(scope='UNRESOLVED', start=None)
        grace = grace_document()['pages'][0]
        score['notes'] = grace['score']['notes']
        page['events'] = grace['events']
        for i, (note, event) in enumerate(zip(score['notes'], page['events'])):
            note['positionInMeasure'] = (.18, .29, .46)[i]
            event.update(sourceNoteIndex=i, startBeat=1.5 + .125 * i, durationFallback=False)
            event['writtenPlacement']['onsetBeats'] = 1.5
            if i < 2:
                event['writtenPlacement']['stealPercent'] = 6.25
            else:
                event.update(durationBeats=1.75)
                event['writtenPlacement']['durationBeats'] = 2
        self.assertEqual(1.5, clock.onset(page, tempo))
        # A broken principal identity cannot prove a different original attack.
        page['events'][0]['writtenPlacement']['principalIndex'] = 0
        self.assertIsNone(clock.onset(page, tempo))

    def test_untrusted_retained_clocks_do_not_move_tempo(self):
        for invalid in (None, {}, placement(-1), placement(4), placement(math.inf), placement(math.nan),
                        dict(placement(2), principalIndex=0), dict(placement(2), durationBeats=0),
                        dict(placement(2), afterGrace=True), dict(placement(2), stealPercent=True)):
            with self.subTest(invalid=invalid):
                page, tempo = fixture('raw')
                page['events'][0]['writtenPlacement'] = invalid
                self.assertIsNone(clock.onset(page, tempo))

    def test_repeated_geometry_on_a_new_page_does_not_borrow_a_clock(self):
        page, tempo = fixture('raw')
        other = copy.deepcopy(page)
        other['events'][0]['writtenPlacement'] = placement(2.5)
        self.assertEqual(2, clock.onset(page, tempo))
        self.assertEqual(2.5, clock.onset(other, tempo))
        self.assertEqual(2, clock.onset(page, tempo))
