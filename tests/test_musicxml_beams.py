# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Literal beam rails and hooks in the rendered MusicXML voice."""

import unittest

from tests import test_musicxml_duration_parts as duration_fixture

event = duration_fixture.event


def anchor(index):
    return dict(pageIndex=0, noteIndex=index)


def fixture(columns, bridges, hooks=(), **extra):
    owners = sorted(i for column in columns for i in column)
    return dict(
        notes=[{} for _ in owners],
        beamSource=dict(
            groups=[dict(id='printed', columns=[dict(members=list(map(anchor, c))) for c in columns],
                         bridges=list(bridges), hooks=list(hooks))],
            detachedColumns=[], noteOrigins=list(map(anchor, owners))),
        **extra)


def beam_values(note):
    return [(int(beam.get('number')), beam.text) for beam in note.findall('beam')]


class BeamExportTests(unittest.TestCase):
    def test_beamed_upper_voice_retains_lane_when_a_shorter_lower_note_releases(self):
        source = fixture(((0,), (1,)), (1,))
        source['beamSource']['noteOrigins'].append(None)
        source['notes'] = [dict(stemDirection=stem, measureIndex=0, staffIndex=0, staffCount=1)
                           for stem in (1, 1, -1)]
        events = [event(0, .75, 72, sourceNoteIndex=0), event(.75, .25, 70, sourceNoteIndex=1),
                  event(0, .5, 60, sourceNoteIndex=2)]
        root = duration_fixture.WrittenDurationPartsTests().export(events, **source)
        self.assertEqual(['begin', 'end'], [b.text for b in root.findall('.//beam')])
        self.assertEqual(['1', '1'], [n.findtext('voice') for n in root.findall('.//note[beam]')])

    def test_flag_outside_a_beamed_dyad_does_not_break_its_stem(self):
        for stem in (1, -1, 0):
            source = fixture(((0, 1), (2, 3), (4, 5)), (1, 1))
            source['beamSource']['noteOrigins'].append(None)
            context = dict(measureIndex=0, staffIndex=0, staffCount=1, beamCount=1)
            source['notes'] = [dict(context, positionInMeasure=.1 + .2*(i // 2) if i < 6 else .1,
                                    staffStep=step, pageY=.3 - .008 * step, stemDirection=-1 if i < 6 else stem)
                               for i, step in enumerate((0, 2, 2, 5, 3, 5, 6))]
            events = [event(.5 * (i // 2) if i < 6 else 0, .5, midi, sourceNoteIndex=i)
                      for i, midi in enumerate((60, 64, 64, 69, 65, 69, 71))]
            root = duration_fixture.WrittenDurationPartsTests().export(events, **source)
            self.assertEqual(7, len(root.findall('.//pitch')))
            self.assertEqual(3 if stem == 1 else 4, len(root.findall('.//chord')))
            self.assertEqual(['begin', 'continue', 'end'] if stem == 1 else ['begin', 'end'],
                             [n.text for n in root.findall('.//beam')])
            if stem == 1:
                self.assertEqual({'2'}, {n.findtext('voice') for n in root.findall('.//note[beam]')})
                self.assertEqual('1', root.find('.//note[pitch]').findtext('voice'))

    def test_independent_beam_beside_opposing_flag(self):
        for stem in (1, -1):
            source = fixture(((0,), (1,)), (1,))
            source['beamSource']['noteOrigins'].append(None)
            context = dict(measureIndex=0, staffIndex=0, staffCount=1, beamCount=1)
            source['notes'] = [dict(context, positionInMeasure=x, staffStep=step,
                                    pageY=.3 - .008 * step, stemDirection=direction)
                               for x, step, direction in ((.1, 0, -1), (.4, 2, -1), (.403, 6, stem))]
            events = [event(0, .5, 60, sourceNoteIndex=0), event(.5, .5, 64, sourceNoteIndex=1),
                      event(.5, .5, 71, sourceNoteIndex=2)]
            root = duration_fixture.WrittenDurationPartsTests().export(events, **source)
            self.assertEqual(['begin', 'end'] if stem == 1 else [], [b.text for b in root.findall('.//beam')])
            self.assertEqual(0 if stem == 1 else 1, len(root.findall('.//chord')))
            self.assertEqual(3, len(root.findall('.//pitch')))

    def test_preserves_lower_dyad_alongside_independent_upper_beam(self):
        source = fixture(((0,), (1,)), (1,))
        source['beamSource']['noteOrigins'].extend((None, None))
        context = dict(measureIndex=0, staffIndex=0, staffCount=1, beamCount=1)
        source['notes'] = [dict(context, positionInMeasure=x, staffStep=step,
                                pageY=.3 - .008 * step, stemDirection=direction)
                           for x, step, direction in ((.1, 7, 1), (.4, 6, 1), (.403, 2, -1), (.403, 0, -1))]
        events = [event(0, .5, 72, sourceNoteIndex=0), event(.5, .5, 71, sourceNoteIndex=1),
                  event(.5, .5, 64, sourceNoteIndex=2), event(.5, .5, 60, sourceNoteIndex=3)]
        root = duration_fixture.WrittenDurationPartsTests().export(events, **source)
        self.assertEqual(['begin', 'end'], [b.text for b in root.findall('.//beam')])
        self.assertEqual(1, len(root.findall('.//chord')))
        self.assertEqual(4, len(root.findall('.//pitch')))

    def test_bridge_requires_one_literal_short_rest_not_padding(self):
        for count in (0, 1, 2):
            context = dict(measureIndex=0, staffIndex=0, staffCount=1)
            source = fixture(((0,), (1,)), (1,))
            source['notes'] = [dict(context, positionInMeasure=x) for x in (.1, .4)]
            source['rests'] = [dict(context, positionInMeasure=.2 + .1*i, durationBeats=.5/count,
                                    kind='LITERAL') for i in range(count)]
            events = [event(0, .5, sourceNoteIndex=0), event(1, .5, sourceNoteIndex=1)]
            root = duration_fixture.WrittenDurationPartsTests().export(events, **source)
            self.assertEqual(['begin', 'end'] if count == 1 else [], [b.text for b in root.findall('.//beam')])
            self.assertFalse(root.findall('.//rest/../beam'))

    def test_two_secondary_runs_and_hook_on_shared_chord_stems(self):
        source = fixture(((0, 1), (2,), (3,), (4,)), (3, 1, 3),
                         (dict(columnIndex=1, level=3, direction='BACKWARD'),))
        events = [event(0, .25, 60, sourceNoteIndex=0),
                  event(0, .25, 64, sourceNoteIndex=1),
                  event(.25, .125, 62, sourceNoteIndex=2),
                  event(.375, .25, 64, sourceNoteIndex=3),
                  event(.625, .25, 65, sourceNoteIndex=4)]
        root = duration_fixture.WrittenDurationPartsTests().export(events, **source)
        notes = root.findall('.//note[pitch]')
        self.assertEqual([False, True, False, False, False], [n.find('chord') is not None for n in notes])
        self.assertEqual([[(1, 'begin'), (2, 'begin')], [],
                          [(1, 'continue'), (2, 'end'), (3, 'backward hook')],
                          [(1, 'continue'), (2, 'begin')], [(1, 'end'), (2, 'end')]],
                         list(map(beam_values, notes)))

    def test_missing_owner_breaks_the_group_without_bridging_the_gap(self):
        source = fixture(((0,), (1,), (2,), (3,)), (3, 3, 3))
        events = [event(.25 * index, .25, 60 + index, sourceNoteIndex=index) for index in (0, 2, 3)]
        root = duration_fixture.WrittenDurationPartsTests().export(events, **source)
        self.assertEqual([[], [(1, 'begin'), (2, 'begin')], [(1, 'end'), (2, 'end')]],
                         list(map(beam_values, root.findall('.//note[pitch]'))))

    def test_short_written_notes_cannot_receive_an_unsupported_beam_level(self):
        source = fixture(((0,), (1,)), (3,))
        events = [event(0, .5, sourceNoteIndex=0), event(.5, .5, sourceNoteIndex=1)]
        root = duration_fixture.WrittenDurationPartsTests().export(events, **source)
        self.assertEqual([[(1, 'begin')], [(1, 'end')]],
                         list(map(beam_values, root.findall('.//note[pitch]'))))

    def test_bar_boundary_gaps_and_extra_chord_heads_never_create_connections(self):
        cases = [
            ([event(3.5, .5, sourceNoteIndex=0), event(4, .5, sourceNoteIndex=1)], (4, 4)),
            ([event(0, .5, sourceNoteIndex=0), event(.75, .5, sourceNoteIndex=1)], (4,)),
            ([event(0, .5, sourceNoteIndex=0), event(0, .5, 64), event(.5, .5, sourceNoteIndex=1)], (4,)),
            ([event(0, .5, sourceNoteIndex=0), event(.5, .5, sourceNoteIndex=1, durationFallback=True)], (4,)),
        ]
        source = fixture(((0,), (1,)), (1,))
        for events, beats in cases:
            with self.subTest(events=events):
                root = duration_fixture.WrittenDurationPartsTests().export(events, beats, **source)
                self.assertEqual([], root.findall('.//beam'))

    def test_beam_precedes_note_notations(self):
        source = fixture(((0,), (1,)), (1,))
        source['notes'] = [dict(measureIndex=0, staffIndex=0, staffCount=1, articulations=i)
                           for i in (1, 0)]
        events = [event(0, .5, sourceNoteIndex=0), event(.5, .5, sourceNoteIndex=1)]
        first = duration_fixture.WrittenDurationPartsTests().export(events, **source).find('.//note')
        self.assertEqual(['beam', 'notations'], [child.tag for child in first][-2:])

    def test_full_beam_group_keeps_available_voice_after_independent_sustain(self):
        source = fixture(((0,), (1,)), (3,))
        events = [event(0, 1.25, 55), event(1, .25, 60, sourceNoteIndex=0),
                  event(1.25, .25, 62, sourceNoteIndex=1)]
        root = duration_fixture.WrittenDurationPartsTests().export(events, **source)
        first, last = root.findall('.//note[beam]')
        self.assertEqual(first.findtext('voice'), last.findtext('voice'))
        self.assertEqual([(1, 'begin'), (2, 'begin')], beam_values(first))
        self.assertEqual([(1, 'end'), (2, 'end')], beam_values(last))

    def test_beam_voice_does_not_displace_an_independent_attack(self):
        source = fixture(((0,), (1,)), (3,))
        events = [event(0, 1.25, 55), event(1, .25, 60, sourceNoteIndex=0),
                  event(1.25, .25, 62, sourceNoteIndex=1), event(1.375, .125, 67)]
        root = duration_fixture.WrittenDurationPartsTests().export(events, **source)
        self.assertEqual([], root.findall('.//beam'))

    def test_matching_voice_numbers_in_separate_parts_do_not_join(self):
        source = fixture(((0,), (1,)), (1,))
        events = [event(0, .5, sourceNoteIndex=0),
                  dict(event(.5, .5, sourceNoteIndex=1), staffIndex=1, staffCount=2)]
        self.assertEqual([], duration_fixture.WrittenDurationPartsTests().export(events, **source).findall('.//beam'))
