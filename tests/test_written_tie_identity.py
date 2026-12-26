# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Different written pitches can yield the same sounding MIDI without sharing a tie."""
from copy import deepcopy
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET

from sheet_music_recognition.midi import write_midi
from sheet_music_recognition.musicxml import write_musicxml
from sheet_music_recognition.navigation import project_navigation
from sheet_music_recognition.performance import perform_expressions
from sheet_music_recognition.rhythmic_feel import _tie_owners
from test_expressive_performance import document as expressive, fermata
from test_navigation_midi import direction, document, note, note_intervals


def pair(written, repeat=False):
    before = dict(note(0, 84), writtenMidi=60, measureIndex=0)
    after = dict(note(1, 84, 1, True), measureIndex=0)
    if written is not None:
        after['writtenMidi'] = written
    return document([2], [before, after], [direction(0, 4), direction(1, 5)] if repeat else [])


class WrittenTieIdentityTest(unittest.TestCase):
    def test_midi_rearticulates_a_different_written_origin(self):
        with tempfile.TemporaryDirectory() as folder:
            output = Path(folder) / 'identity.mid'
            for written in (60, 72, None):
                doc = pair(written)
                saved = deepcopy(doc)
                write_midi(doc, output)
                expected = [(84, 0, 960)] if written == 60 else [(84, 0, 480), (84, 480, 960)]
                self.assertEqual(expected, note_intervals(output.read_bytes()))
                self.assertEqual(saved, doc)

    def test_musicxml_links_only_equal_written_and_sounding_heads(self):
        with tempfile.TemporaryDirectory() as folder:
            output = Path(folder) / 'identity.musicxml'
            for written in (60, 72, None):
                write_musicxml(pair(written), output)
                root = ET.parse(output)
                for tag in ('tie', 'tied'):
                    self.assertEqual(2 if written == 60 else 0, len(root.findall('.//' + tag)))

    def test_a_repeat_uses_the_same_pitch_ownership_on_both_visits(self):
        for written in (60, 72, None):
            events = project_navigation(pair(written, True))['pages'][0]['events']
            self.assertEqual([False, written == 60] * 2, [e['tiedFromPrevious'] for e in events])

    def test_a_hold_does_not_swallow_a_different_written_pitch(self):
        for written in (60, 72, None):
            doc = expressive([fermata()])
            first, second = doc['pages'][0]['events']
            first.update(midi=84, writtenMidi=60)
            second.update(midi=84, tiedFromPrevious=True)
            if written is not None:
                second['writtenMidi'] = written
            performed = perform_expressions(doc, 120)['pages'][0]
            self.assertEqual(1 if written == 60 else 2, len(performed['events']))
            self.assertEqual(6, performed['totalBeats'])

    def test_swing_veto_uses_only_the_confirmed_tie_owners(self):
        for written in (60, 72, None):
            events = pair(written)['pages'][0]['events']
            self.assertEqual({0, 1} if written == 60 else set(), _tie_owners(events))

    def test_two_sounding_unisons_are_distinguished_by_their_written_heads(self):
        events = pair(60)['pages'][0]['events']
        events.insert(0, dict(events[0], writtenMidi=72))
        self.assertEqual({1, 2}, _tie_owners(events))
        events[0]['writtenMidi'] = 60
        self.assertEqual(set(), _tie_owners(events))

    def test_untransposed_explicit_midi_and_plain_event_still_match(self):
        events = pair(None)['pages'][0]['events']
        events[0]['writtenMidi'] = 84
        self.assertEqual({0, 1}, _tie_owners(events))
        events[1]['midi'] = 85
        events[1]['writtenMidi'] = 84
        self.assertEqual(set(), _tie_owners(events))

    def test_missing_or_invalid_written_value_cannot_merge_unrelated_heads(self):
        for malformed in (None, True, -1, 128, []):
            events = pair(None)['pages'][0]['events']
            for event in events:
                event['writtenMidi'] = malformed
            self.assertEqual(set(), _tie_owners(events))

    def test_hidden_lower_staff_still_requires_the_same_written_pitch(self):
        events = pair(60)['pages'][0]['events']
        events[0]['staffCount'] = 2
        self.assertEqual({0, 1}, _tie_owners(events))
        events[1]['writtenMidi'] = 72
        self.assertEqual(set(), _tie_owners(events))
