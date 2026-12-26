# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Identical column positions in different systems have distinct owners."""
from copy import deepcopy
import unittest
from sheet_music_recognition.source_tempo_clock import onset, rhythmic_changes
from sheet_music_recognition.midi import performance_events
from sheet_music_recognition.musicxml import DIVISIONS
from test_source_tempo_clock import document
from test_musicxml_detail import export


def systems(count):
    page = document()['pages'][0]
    score = page['score']
    page.update(measureBeats=[4] * count, totalBeats=4 * count)
    page['events'] = [dict(page['events'][0], sourceNoteIndex=i, startBeat=4 * i + 1.5, measureIndex=i)
                      for i in range(count)]
    score['measures'] = [dict(score['measures'][0], top=i / count, bottom=(i + .75) / count)
                         for i in range(count)]
    for field in ('notes', 'tempoChanges'):
        score[field] = [dict(score[field][0], measureIndex=i) for i in range(count)]
    original = score['expressiveEvents'][0]
    score['expressiveEvents'] = [dict(deepcopy(original), eventId=f'caption:{i}',
        start=dict(original['start'], measureIndex=i),
        targetEventId=original['targetEventId'].replace('column:0:', f'column:{i}:')) for i in range(count)]
    return page


class SystemTempoOwnersTest(unittest.TestCase):
    def test_equal_visual_x_is_local_to_the_owned_source_measure(self):
        page = systems(3)
        before = deepcopy(page)
        changes = page['score']['tempoChanges']
        self.assertEqual([1.5] * 3, [onset(page, c) for c in changes])
        self.assertEqual([.375] * 3, [c['positionInMeasure'] for c in rhythmic_changes(page)])
        self.assertEqual(before, page)

    def test_same_system_conflict_does_not_poison_other_system(self):
        page = systems(2)
        expressions = page['score']['expressiveEvents']
        expressions.append(dict(expressions[0], eventId='conflict'))
        self.assertEqual([.374, .375], [c['positionInMeasure'] for c in rhythmic_changes(page)])

    def test_numeric_directions_and_midi_align_on_both_attacks(self):
        page = systems(2)
        _, events, _ = performance_events(dict(pages=[page]), 120)
        self.assertEqual([0, 720, 2640], [t for t, _, msg in events if msg[:3] == bytes([255, 81, 3])])
        marks = [d for d in export(page).iter('direction') if d.find("sound[@tempo='96']") is not None]
        self.assertEqual([3 * DIVISIONS // 2] * 2, [int(m.findtext('offset')) for m in marks])
