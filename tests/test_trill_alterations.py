# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from sheet_music_recognition.boundary_ties import resolve_boundary_ties
from sheet_music_recognition.midi import write_midi
from sheet_music_recognition.trill_performance import bind
from test_boundary_ties import document
from test_navigation_midi import note_intervals


def sample(tie=False):
    doc = document()
    first, page = doc['pages']
    first['events'][0].update(midi=61, boundaryAccidental=1, measureIndex=0)
    prior = page['events'][0]
    prior.update(measureIndex=0, durationBeats=1)
    if not tie:
        prior.update(midi=61, boundaryTies=0, boundaryAccidental=1)
    page['events'].append(dict(measureIndex=0, staffIndex=0, staffCount=1, sourceNoteIndex=1,
                               startBeat=1, durationBeats=3, midi=59, tiedFromPrevious=False))
    head = page['score']['notes'][0]
    head.update(measureIndex=0, staffIndex=0, staffCount=1, staffStep=-2, positionInMeasure=0,
                clefBottomDiatonic=30, writtenAccidental=2 if tie else 1)
    page['score']['notes'].append(dict(head, positionInMeasure=.25, staffStep=-3,
                                       articulations=32, writtenAccidental=2))
    return doc


def upper(doc):
    return bind(doc)['pages'][1]['events'][1].get('_trillUpperMidi')


class TrillAlterationsTest(unittest.TestCase):
    def test_raw_and_already_joined_exports_have_identical_sounding_neighbors(self):
        raw = sample(tie=True)
        joined = resolve_boundary_ties(raw)
        with TemporaryDirectory() as folder:
            path = Path(folder) / 'trill.mid'
            for doc in (raw, joined):
                snapshot = copy.deepcopy(doc)
                write_midi(doc, path)
                attacks = {pitch for pitch, onset, _ in note_intervals(path.read_bytes()) if onset >= 2400}
                self.assertEqual({59, 60}, attacks)
                self.assertEqual(snapshot, doc)

    def test_ordinary_attack_and_proved_printed_mark_keep_their_alteration(self):
        self.assertEqual(61, upper(sample()))
        doc = resolve_boundary_ties(sample(tie=True))
        doc['pages'][1]['printedAccidentals'] = [dict(noteIndex=0, accidental=1)]
        self.assertEqual(61, upper(doc))
        doc['pages'][1]['score']['notes'][1]['articulations'] |= 2 << 9
        self.assertEqual(60, upper(doc))

    def test_matching_register_survives_a_clef_change(self):
        doc = sample()
        note = doc['pages'][1]['score']['notes'][0]
        note.update(clefBottomDiatonic=18, staffStep=10)
        self.assertEqual(61, upper(doc))
        note['staffStep'] = 3
        doc['pages'][1]['events'][0]['midi'] -= 12
        self.assertEqual(60, upper(doc))

    def test_stale_or_simultaneous_neighbor_cannot_seed_a_trill(self):
        for field, value in (('sourceNoteIndex', 1), ('staffIndex', 1), ('midi', 60),
                             ('clefInferred', True), ('startBeat', 1)):
            with self.subTest(field=field):
                doc = sample()
                page = doc['pages'][1]
                page['events'][0][field] = value
                if field == 'startBeat':
                    page['score']['notes'][0]['positionInMeasure'] = .25
                self.assertEqual(60, upper(doc))

    def test_conflicting_simultaneous_alterations_do_not_choose_by_input_order(self):
        for reverse in (False, True):
            doc = sample()
            page = doc['pages'][1]
            notes = page['score']['notes']
            notes.append(dict(notes[0], writtenAccidental=0))
            events = page['events']
            events.append(dict(events[0], midi=60, sourceNoteIndex=2))
            if reverse:
                notes.reverse()
                events.reverse()
                for i, event in enumerate(events):
                    event['sourceNoteIndex'] = i
            self.assertIsNone(upper(doc))
