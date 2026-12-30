# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
from copy import deepcopy
from hashlib import sha256
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
import xml.etree.ElementTree as ET

from sheet_music_recognition import clock_context, midi, musicxml, part_pitch


def page(label, index=0):
    count = 4
    source = clock_context.unavailable(count, 1, 0)
    source['origin'].update(documentSha256='1'*64, physicalPageIndex=index, physicalPageCount=5,
                            width=1024, height=512, rasterSha256='2'*64, labelsSha256='3'*64,
                            annotationRasterSha256='2'*64)
    source['partWords'].append(dict(
        ordinal=0, system=0, firstMeasure=0, measureAfterLast=1, text=label,
        textSha256=sha256(label.encode()).hexdigest(), canonicalPart='',
        bounds=dict(left=.04, top=.37, right=.2, bottom=.43),
        role='UNKNOWN_LABEL_RIVAL', sampledMembers=60, sampledSha256='4'*64, status='UNKNOWN'))
    rows = [dict(measureIndex=0, staffIndex=0, staffCount=1, tiedFromPrevious=False)
            for _ in range(count)]
    notes = [dict(row, positionInMeasure=i/4, staffStep=0, pageY=.4, clefBottomDiatonic=30,
                  writtenAccidental=2, octaveShift=0, stemDirection=1,
                  unbeamedDurationBeats=1., beamCount=0, augmentationDots=0, articulations=0,
                  tupletDivisor=1, tupletNormalNotes=1, leadingRestBeats=0., followingRestBeats=0.)
             for i, row in enumerate(rows)]
    events = [dict(row, midi=64, sourceNoteIndex=i, startBeat=i, durationBeats=1)
              for i, row in enumerate(rows)]
    return dict(sourcePage=index+1, width=1024, height=512, events=events,
                totalBeats=4, measureBeats=[4], score=dict(
                    clockContextSource=source, notes=notes,
                    measures=[dict(left=.24, right=.97, top=.16, bottom=.68)]))


class PartPitchTest(unittest.TestCase):
    def test_export_checks_the_final_spelling_without_restricting_midi(self):
        with TemporaryDirectory() as directory:
            path = Path(directory) / 'pitch.musicxml'
            for alter in (-2, -1, 0):
                source = page('Clarinet in Bb')
                for note, event in zip(source['score']['notes'], source['events']):
                    note.update(staffStep=-30, writtenAccidental=alter)
                    event.update(midi=12 + alter)
                doc = dict(pages=[source])
                musicxml.write_musicxml(doc, path, written_pitch=True)
                pitch = ET.parse(path).find('.//pitch')
                self.assertEqual(('C', '0', str(alter)), (pitch.findtext('step'),
                    pitch.findtext('octave'), pitch.findtext('alter', '0')))
                before = path.read_bytes()
                with self.assertRaisesRegex(ValueError, 'Pitch octave'):
                    musicxml.write_musicxml(doc, path)
                self.assertEqual(before, path.read_bytes())
                _, events, _ = midi.performance_events(doc)
                self.assertEqual([10 + alter] * 4, [e[1] for _, _, e in events
                                                     if e[0] & 240 == 144 and e[2]])

    def test_transposition_boundary_requires_both_written_and_sounding_identity(self):
        for instrument, written, connected in (('Clarinet in Bb', 64, True),
                                                ('Clarinet in A', 64, False),
                                                ('Clarinet in A', 65, False)):
            with self.subTest(instrument=instrument, written=written):
                first = page('Clarinet in Bb')
                second = page(instrument, 1)
                second['score']['notes'][0].update(tiedFromPrevious=True, staffStep=written - 64)
                second['events'][0].update(tiedFromPrevious=True, midi=written)
                doc = dict(pages=[first, second])
                before = deepcopy(doc)
                ppq, events, _ = midi.performance_events(doc)
                attacks = [e[1] for tick, _, e in events if tick == 4 * ppq and e[0] & 240 == 144 and e[2]]
                self.assertEqual([] if connected else [written - 3], attacks)
                with TemporaryDirectory() as directory:
                    path = Path(directory) / 'tie.musicxml'
                    for written_pitch in (False, True):
                        musicxml.write_musicxml(doc, path, written_pitch=written_pitch)
                        root = ET.parse(path)
                        self.assertEqual(2 if connected else 0, len(root.findall('.//note/tie')))
                        self.assertEqual(2 if connected else 0, len(root.findall('.//notations/tied')))
                self.assertEqual(before, doc)

    def test_sounding_projection_preserves_an_existing_written_base(self):
        source = page('Horn in F')
        source['events'][0].update(writtenMidi=64, midi=88)
        event = part_pitch.sounding(dict(pages=[source]))['pages'][0]['events'][0]
        self.assertEqual((64, 81), (event['writtenMidi'], event['midi']))

    def test_selected_systems_and_concert_default(self):
        source = dict(pages=[page('Clarinet in B\u266d'), page('Clarinet', 2), page('Tenor Sax in Bb', 4)])
        original = deepcopy(source)
        result, _, _ = midi.performed_document(source)
        self.assertEqual([62]*4+[64]*4+[50]*4, [e['midi'] for p in result['pages'] for e in p['events']])
        with TemporaryDirectory() as folder:
            path = Path(folder)/'output.musicxml'
            musicxml.write_musicxml(source, path, written_pitch=True)
            written = ET.parse(path)
            self.assertEqual(['E']*12, [e.text for e in written.findall('.//pitch/step')])
            self.assertEqual(['-2', '0', '-2'], [e.text for e in written.findall('.//transpose/chromatic')])
            self.assertEqual('-1', written.findtext('.//transpose/octave-change'))
            musicxml.write_musicxml(source, path)
            concert = ET.parse(path)
            self.assertIsNone(concert.find('.//transpose'))
            self.assertEqual(['D']*4+['E']*4+['D']*4, [e.text for e in concert.findall('.//pitch/step')])
            self.assertEqual(['-2', '0', '-2'], [e.text for e in concert.findall('.//key/fifths')])
        self.assertEqual(source, original)

    def test_abstention_and_explicit_import(self):
        explicit = page('Horn in F')
        self.assertEqual({(0, 0): (-4, -7)}, part_pitch.intervals(explicit))
        for key in ('Clarinet', 'Horn', 'Trumpet in C', 'Flute in Bb', 'Horn in F concert pitch'):
            self.assertEqual({}, part_pitch.intervals(page(key)))
        for mutation in (lambda p: p.update(sourcePage=4), lambda p: p['score'].pop('clockContextSource'),
                         lambda p: p['score'].update(transpose=-3),
                         lambda p: p['score']['clockContextSource']['partWords'][0].update(text='Clarinet in A')):
            control = deepcopy(explicit)
            mutation(control)
            self.assertEqual({}, part_pitch.intervals(control))
        root = ET.fromstring('<score-partwise><part id="P1"><measure><attributes>'
                             '<transpose><chromatic>-3</chromatic></transpose>'
                             '</attributes></measure></part></score-partwise>')
        original = ET.tostring(root)
        for written in (False, True):
            part_pitch.notation(root, [], [explicit], written, set())
            self.assertEqual(original, ET.tostring(root))

    def test_joined_fragments_must_agree(self):
        for second in ('Clarinet in A', 'Clarinet in Bb', 'Clarinet'):
            p = page('Clarinet in A')
            score = p['score']
            ctx = score['clockContextSource']
            score['measures'] = [dict(left=.24, right=.94, top=y-.15, bottom=y+.15) for y in (.25, .75)]
            ctx.update(noteCount=8, measureCount=2)
            ctx['partWords'] = [dict(page(label)['score']['clockContextSource']['partWords'][0],
                                     ordinal=i, firstMeasure=i, measureAfterLast=i+1, system=i,
                                     bounds=dict(left=.04, right=.2, top=y-.03, bottom=y+.03))
                                for i, (y, label) in enumerate(zip((.25, .75), ('Clarinet in A', second)))]
            score['notes'] = [dict(n, measureIndex=i, pageY=y, beamCount=1, unbeamedDurationBeats=.5)
                              for i, y in enumerate((.25, .75)) for n in score['notes']]
            p['events'] = [dict(n, measureIndex=i, startBeat=i*2+j*.5, durationBeats=.5, sourceNoteIndex=i*4+j)
                           for i in range(2) for j, n in enumerate(p['events'])]
            p.update(measureBeats=[2., 2.])
            self.assertEqual(1 if second == 'Clarinet' else 2, len(part_pitch.intervals(p)))
            p['printedMeasureContinuations'] = [1]
            expected = 61 if second == 'Clarinet in A' else 64
            self.assertEqual([expected]*8, [n['midi'] for n in part_pitch.sounding(dict(pages=[p]))['pages'][0]['events']])

    def test_full_measure_rest_can_confirm_a_silent_neighbor_only(self):
        p = page('Clarinet in A')
        score = p['score']
        context = score['clockContextSource']
        other = page('Horn in F')['score']['clockContextSource']['partWords'][0]
        other.update(ordinal=1, bounds=dict(left=.04, top=.57, right=.2, bottom=.63))
        context['partWords'].append(other)
        for note in score['notes'] + p['events']:
            note.update(staffCount=2)
        rest = dict(measureIndex=0, staffIndex=1, staffCount=2, positionInMeasure=.5,
                    pageY=.6, pageHeight=.04, durationBeats=4, kind='FULL_MEASURE')
        for rests in ([rest], [], [rest, rest], [dict(rest, pageY=.4)], [dict(rest, kind='LITERAL')]):
            with self.subTest(rests=rests):
                score['rests'] = rests
                context['restCount'] = len(rests)
                self.assertEqual({(0, 0): (-2, -3)} if rests == [rest] else {}, part_pitch.intervals(p))
                sounded = part_pitch.sounding(dict(pages=[p]))
                self.assertEqual([61 if rests == [rest] else 64] * 4,
                                 [e['midi'] for e in sounded['pages'][0]['events']])

    def test_same_index_in_a_different_roster_cannot_supply_a_transposition(self):
        first, second = page('Clarinet in Bb'), page('Clarinet in A', 1)
        score = second['score']
        context = score['clockContextSource']
        other = page('Flute')['score']['clockContextSource']['partWords'][0]
        other.update(ordinal=1, bounds=dict(left=.04, top=.57, right=.2, bottom=.63))
        context['partWords'].append(other)
        for note in score['notes'] + second['events']:
            note['staffCount'] = 2
        score['rests'] = [dict(measureIndex=0, staffIndex=1, staffCount=2, positionInMeasure=.5,
                               pageY=.6, pageHeight=.04, durationBeats=4, kind='FULL_MEASURE')]
        context['restCount'] = 1
        doc = dict(pages=[first, second])
        with TemporaryDirectory() as folder:
            path = Path(folder) / 'parts.musicxml'
            for written in (False, True):
                musicxml.write_musicxml(doc, path, written_pitch=written)
                root = ET.parse(path)
                values = ('transpose/chromatic' if written else 'key/fifths')
                for identity, expected in [('P1C1', [-2, 0]), ('P1C2', [0, -3] if written else [0, 3])]:
                    measures = root.findall(f"part[@id='{identity}']/measure")
                    self.assertEqual(expected, [int(m.findtext('attributes/' + values, '0')) for m in measures])

    def test_interval_moves_with_its_row_when_the_upper_part_enters_and_leaves(self):
        from sheet_music_recognition import staff_layout
        notes, events, measures, words = [], [], [], []
        for bar, count in enumerate((2, 3, 3, 2)):
            top = .02 + bar * .24
            measures.append(dict(left=.24, right=.96, top=top, bottom=top+.22))
            for staff in range(count):
                role = staff + 3 - count
                y = top + (.03, .12, .18)[role]
                row = page(('Flute', 'Clarinet in Bb', 'Cello')[role])
                word = row['score']['clockContextSource']['partWords'][0]
                words.append(dict(word, ordinal=len(words), system=bar, firstMeasure=bar,
                                  measureAfterLast=bar+1, bounds=dict(left=.02, right=.2, top=y-.01, bottom=y+.01)))
                for n, e in zip(row['score']['notes'], row['events']):
                    owner = dict(staffCount=count, staffIndex=staff, measureIndex=bar)
                    events.append(dict(e, **owner, startBeat=bar*4+e['startBeat'],
                                       midi=(72,64,48)[role], sourceNoteIndex=len(notes)))
                    notes.append(dict(n, **owner, pageY=y, clefBottomDiatonic=18 if role == 2 else 30))
        context = clock_context.unavailable(len(notes), len(measures), 0)
        context.update(origin=row['score']['clockContextSource']['origin'], partWords=words)
        row.update(events=events, totalBeats=16, measureBeats=[4]*4,
                   score=dict(notes=notes, measures=measures, clockContextSource=context))
        doc = dict(pages=[row])
        self.assertEqual({0}, staff_layout.accompaniment_pages(doc))
        before = deepcopy(doc)
        sounding = part_pitch.sounding(doc)['pages'][0]['events']
        self.assertEqual([62]*16, [n['midi'] for n in sounding if n['staffIndex'] == n['staffCount']-2])
        with TemporaryDirectory() as folder:
            path = Path(folder) / 'parts.musicxml'
            for written in (False, True):
                musicxml.write_musicxml(doc, path, written_pitch=written)
                parts = ET.parse(path).findall('part')
                self.assertEqual([8, 16, 16], [len(p.findall('.//pitch')) for p in parts])
                self.assertEqual(['E' if written else 'D']*16,
                                 [e.text for e in parts[1].findall('.//pitch/step')])
                self.assertEqual(['0', '0' if written else '-2', '0'],
                                 [p.findtext('measure/attributes/key/fifths') for p in parts])
                self.assertEqual([[], ['-2'] if written else [], []],
                                 [[e.text for e in p.findall('.//transpose/chromatic')] for p in parts])
        self.assertEqual(before, doc)

        # A separate two-staff piece with a resting row qualifies the XML part
        # IDs by staff count. It must not change the opening clarinet's key.
        tail = page('Flute')
        source = tail['score']['clockContextSource']
        source['origin']['documentSha256'] = '5'*64
        for n in tail['score']['notes'] + tail['events']:
            n['staffCount'] = 2
        tail['score']['rests'] = [dict(measureIndex=0, staffIndex=1, staffCount=2, positionInMeasure=.5,
                                      pageY=.6, pageHeight=.04, durationBeats=4, kind='FULL_MEASURE')]
        source['restCount'] = 1
        with TemporaryDirectory() as folder:
            path = Path(folder) / 'works.musicxml'
            musicxml.write_musicxml(dict(pages=[row, tail]), path)
            mixed = ET.parse(path)
            self.assertEqual(['D']*16, [n.text for n in mixed.findall("part[@id='P2C3']//pitch/step")])
            self.assertIsNone(mixed.find("part[@id='P2C2']//pitch"))
