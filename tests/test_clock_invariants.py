# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Generated invariants for the shared performed clock, independent of raster fixtures."""
import random
import unittest
from unittest.mock import patch

from sheet_music_recognition.audio import _sample_events
from sheet_music_recognition.midi import performance_events
from test_navigation_midi import direction, document, note
from test_sustained_visit import timeline


def two_visits(beats, directions):
    """Replay a known route so differing note attacks test projection, not routing."""
    assert directions == [direction(0, 4), direction(len(beats), 5)]
    occurrences = []
    time = 0
    for i, duration in enumerate(beats * 2):
        bar = i % len(beats)
        occurrences.append(dict(occurrenceId=str(i), performanceStartBeat=time,
                                performanceEndBeat=time + duration,
                                start=dict(measureIndex=bar, quarterBeatOffset=0),
                                end=dict(measureIndex=bar + 1, quarterBeatOffset=0)))
        time += duration
    return dict(complete=True, diagnostics=[], occurrences=occurrences)


def overlapping(rng, total):
    for _ in range(rng.randint(1, 12)):
        start = rng.randrange(int(total * 4))
        stop = rng.randint(start + 1, int(total * 4))
        row = note(start / 4, rng.choice((60, 60, 60, 64)), (stop - start) / 4)
        row.update(rng.choice(({}, {}, dict(staffCount=2), dict(tremoloBeats=.5),
                               dict(glissando=dict(style='white_keys', targetMidi=69)),
                               dict(guitarEffect=dict(type='dead')))))
        yield row


def numeric(rng, index):
    return dict(measureIndex=index, positionInMeasure=rng.choice((0, .25, .5, .75)),
                bpm=rng.choice((60, 73, 98, 120, 165)))


def paginate(bars):
    pages = []
    for group in bars:
        notes, changes, offset = [], [], 0
        for index, (duration, attacks, tempo) in enumerate(group):
            notes.extend(dict(n, startBeat=n['startBeat'] + offset, measureIndex=index) for n in attacks)
            changes.append(dict(tempo, measureIndex=index))
            offset += duration
        pages.append(document([b[0] for b in group], notes, [], changes)['pages'][0])
    return dict(pages=pages)


class ClockInvariantsTest(unittest.TestCase):
    @patch('sheet_music_recognition.navigation._route', new=two_visits)
    def test_repeating_whole_passages_preserves_all_attacks_and_releases(self):
        rng = random.Random(715)
        for trial in range(32):
            with self.subTest(trial=trial):
                beats = [rng.choice((1 / 3, 2 / 3, 1, 2, 3, 4)) for _ in range(rng.randint(2, 8))]
                rows = list(overlapping(rng, sum(beats)))
                changes = [numeric(rng, i) for i in range(len(beats))]
                _, once, length = performance_events(document(beats, rows, [], changes))
                marks = [direction(0, 4), direction(len(beats), 5)]
                _, twice, end = performance_events(document(beats, rows, marks, changes))
                original = timeline(once)
                self.assertEqual(2 * length, end)
                self.assertEqual(sorted(original + [(t + length, k, p) for t, k, p in original]),
                                 timeline(twice))

    def test_moving_a_page_break_preserves_midi_and_audio_clock(self):
        rng = random.Random(9561)
        for trial in range(24):
            with self.subTest(trial=trial):
                bars = []
                for i in range(rng.randint(2, 7)):
                    duration = rng.choice((2, 3, 4))
                    bars.append((duration, list(overlapping(rng, duration)), numeric(rng, i)))
                cut = rng.randrange(1, len(bars))
                single, split = paginate([bars]), paginate([bars[:cut], bars[cut:]])
                self.assertEqual(performance_events(single), performance_events(split))
                self.assertEqual(_sample_events(single, 120), _sample_events(split, 120))
