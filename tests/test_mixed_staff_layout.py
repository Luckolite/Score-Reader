# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Original score fixture for staff identity at an expanded system."""
import copy
from pathlib import Path
import tempfile
import unittest
from xml.etree import ElementTree

from sheet_music_recognition.musicxml import DIVISIONS, write_musicxml


def document(opening=True, spaced=True, known_bass=True):
    source, events, measures = [], [], []
    rows = [(0.1, (0.12, 0.18) if opening else (0.12, 0.20, 0.26)),
            (0.35, (0.37, 0.47, 0.53) if spaced else (0.37, 0.43, 0.49)),
            (0.65, (0.67, 0.77, 0.83))]
    for measure, (top, centers) in enumerate(rows):
        count = len(centers)
        measures.append(dict(top=top, bottom=centers[-1]+.02, left=.1, right=.9))
        for lane,y in enumerate(centers):
            bass = lane == count - 1
            clef = (18 if known_bass else -1) if bass else 30
            role = lane + (count == 2)
            for beat in range(3):
                fields = dict(measureIndex=measure, staffCount=count, staffIndex=lane)
                source.append(dict(fields, pageY=y, clefBottomDiatonic=clef))
                events.append(dict(fields, startBeat=measure*4+beat, durationBeats=1,
                                   sourceNoteIndex=len(source)-1, clefInferred=clef<0,
                                   midi=(72,64,48)[role]+beat))
    return dict(pages=[dict(score=dict(measures=measures,notes=source),
                            measureBeats=[4]*len(rows),events=events)])


class MixedStaffLayoutTests(unittest.TestCase):
    def render(self, score):
        before = copy.deepcopy(score)
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'opening.musicxml'
            write_musicxml(score, path)
            root = ElementTree.parse(path).getroot()
        self.assertEqual(before,score)
        return root

    def test_piano_keeps_its_parts_when_an_upper_staff_enters(self):
        for known in (True, False):
            with self.subTest(known_bass=known):
                root = self.render(document(known_bass=known))
                parts = root.findall('part')
                self.assertEqual(['P1','P2','P3'],[part.get('id') for part in parts])
                self.assertEqual([0,3,3],[len(part.findall('measure[1]/note[pitch]')) for part in parts])
                self.assertEqual([3,3,3],[len(part.findall('measure[2]/note[pitch]')) for part in parts])
                for part, first in zip(parts, ('5','4','3')):
                    note = part.find('measure[2]/note[pitch]')
                    self.assertEqual(first, note.findtext('pitch/octave'))
                    self.assertEqual(str(DIVISIONS), note.findtext('duration'))
                self.assertEqual('F', parts[2].findtext('measure[1]/attributes/clef/sign'))

    def test_equally_spaced_trio_is_ambiguous(self):
        root = self.render(document(spaced=False))
        self.assertEqual([3,3,0],[len(part.findall('measure[1]/note[pitch]'))
                                 for part in root.findall('part')])

    def test_stable_staff_roster_preserves_existing_ownership(self):
        root = self.render(document(opening=False))
        self.assertEqual([3,3,3],[len(part.findall('measure[1]/note[pitch]'))
                                 for part in root.findall('part')])


    @staticmethod
    def optically_braced_document():
        source = document(spaced=False)
        page = source['pages'][0]
        page['printedSystemBraces'] = []
        for index, region in enumerate(page['score']['measures']):
            bounds = [region[key] for key in ('left', 'right', 'top', 'bottom')]
            page['printedSystemBraces'].append(dict(firstMeasureIndex=index, measureCount=1,
                staffCount=2 if index == 0 else 3, openingBounds=bounds, closingBounds=list(bounds)))
        return source

    def test_piano_pedal_follows_only_proven_pair_across_entrance(self):
        from sheet_music_recognition.midi import performance_events
        from sheet_music_recognition.performance import perform_expressions

        def mark(kind, bar, count, lane):
            return dict(eventId=kind, kind=kind, start=dict(measureIndex=bar, quarterBeatOffset=1),
                        end=None, scope='PART', staffIndex=lane, staffCount=count, targetEventId=None,
                        strength='UNSPECIFIED', qualifierText='', evidence=[dict(
                            sourceId='synthetic', pageIndex=0, visualX=.2, staffIndex=lane,
                            staffCount=count, printedText=kind)])

        source = self.optically_braced_document()
        page = source['pages'][0]
        page['totalBeats'] = 12
        page['score']['expressiveEvents'] = [mark('PEDAL_DOWN', 0, 2, 1), mark('PEDAL_UP', 1, 3, 2)]
        original = copy.deepcopy(source)
        ppq, events, _ = performance_events(source)
        self.assertEqual(original, source)
        controls = [(tick / ppq, msg[0] & 15, msg[2]) for tick, _, msg in events
                    if msg[0] & 240 == 176 and msg[1] == 64]
        for tick, _, msg in events:
            if msg[0] & 240 == 144 and msg[2] and tick < 5*ppq:
                observed = [(beat, value) for beat, channel, value in controls if channel == msg[0] & 15]
                self.assertEqual([] if msg[1] >= 72 else [(1, 127), (5, 0)], observed)
        self.assertEqual({1, 5}, {step[0] for step in controls})
        for issue in ('unproved', 'wrong_staff', 'wrong_ink', 'stale_count'):
            with self.subTest(issue=issue):
                doc = copy.deepcopy(original)
                p = doc['pages'][0]
                marks = p['score']['expressiveEvents']
                if issue == 'unproved':
                    del p['printedSystemBraces']
                    p['score']['notes'][0]['clefBottomDiatonic'] = -1
                elif issue == 'wrong_staff':
                    marks[1] = mark('PEDAL_UP', 1, 3, 0)
                elif issue == 'wrong_ink':
                    marks[1]['evidence'][0]['staffIndex'] = 1
                else:
                    marks[1] = mark('PEDAL_UP', 1, 2, 1)
                result = perform_expressions(doc, 120)
                self.assertFalse(result['pages'][0]['pedalControls'])
                self.assertTrue(result['expressivePerformance'][0]['diagnostics'])

    @staticmethod
    def spread_document():
        source = MixedStaffLayoutTests.optically_braced_document()
        page = source['pages'][0]
        score = page['score']
        page['pageLayout'] = dict(division=.3, regions=[dict(left=0, right=.5), dict(left=.5, right=1)],
                                  analysisMeasureBoxes=copy.deepcopy(score['measures']))
        for i, (m, row) in enumerate(zip(score['measures'], page['printedSystemBraces'])):
            m.update(left=.55 if i else .05, right=.95 if i else .45)
            if i:
                m.update(top=m['top']-.25, bottom=m['bottom']-.25)
            bounds = [m[key] for key in ('left', 'right', 'top', 'bottom')]
            row.update(openingBounds=bounds, closingBounds=list(bounds))
        for note in score['notes']:
            if note['measureIndex']:
                note['pageY'] -= .25
        return source

    def test_spread_uses_only_the_proved_page_seam(self):
        from sheet_music_recognition.staff_layout import accompaniment_counts, has_braced_accompaniment
        source = self.spread_document()
        page = source['pages'][0]
        self.assertEqual({0: 2, 1: 3, 2: 3}, accompaniment_counts(page))
        voice, piano = self.render(source).findall('part')
        self.assertEqual([0, 3, 3], [len(m.findall('note[pitch]')) for m in voice.findall('measure')])
        self.assertEqual([6, 6, 6], [len(m.findall('note[pitch]')) for m in piano.findall('measure')])
        for kind in ('no_layout', 'misregistered', 'overlap', 'stale'):
            variant = copy.deepcopy(source)
            p = variant['pages'][0]
            if kind == 'no_layout':
                del p['pageLayout']
            if kind == 'misregistered':
                p['pageLayout']['division'] = .6
            if kind == 'overlap':
                p['score']['measures'][0]['right'] = .65
                for key in ('openingBounds', 'closingBounds'):
                    p['printedSystemBraces'][0][key][1] = .65
            if kind == 'stale':
                p['printedSystemBraces'][0]['openingBounds'][0] += .1
            self.assertFalse(has_braced_accompaniment(variant), kind)

    def test_proven_braces_export_one_piano_through_the_voice_entrance(self):
        root = self.render(self.optically_braced_document())
        voice, piano = root.findall('part')
        self.assertEqual(['P1', 'P2'], [voice.get('id'), piano.get('id')])
        self.assertEqual('2', piano.findtext('measure[1]/attributes/staves'))
        self.assertEqual('brace', piano.findtext('measure[1]/attributes/part-symbol'))
        self.assertEqual([0, 3, 3], [len(m.findall('note[pitch]')) for m in voice.findall('measure')])
        for measure in piano.findall('measure'):
            self.assertEqual(['1'] * 3 + ['2'] * 3, [n.findtext('staff') for n in measure.findall('note[pitch]')])
            self.assertEqual([str(DIVISIONS * 4)], [n.text for n in measure.findall('backup/duration')])

    def test_braced_silent_lanes_keep_piano_and_direction_ownership(self):
        for silent in ({0}, {1}, {2}, {0, 1}, {0, 2}, {1, 2}):
            with self.subTest(silent=silent):
                source = self.optically_braced_document()
                page = source['pages'][0]
                keep = [(n, e) for n, e in zip(page['score']['notes'], page['events'], strict=True)
                        if n['staffIndex'] + 3 - n['staffCount'] not in silent]
                page['score']['notes'] = [dict(n, positionInMeasure=e['startBeat'] % 4 / 4) for n, e in keep]
                page['events'] = [dict(e, sourceNoteIndex=i, durationFallback=False)
                                  for i, (_, e) in enumerate(keep)]
                page['score']['dynamicChanges'] = [
                    dict(measureIndex=m, positionInMeasure=0, staffCount=count, staffIndex=i,
                         direction=0, decibels=6)
                    for m, count in enumerate((2, 3, 3)) for i in range(count)
                    if i + 3 - count not in silent]
                root = self.render(source)
                self.assertEqual(['P1', 'P2'], [p.get('id') for p in root.findall('part')])
                voice, piano = root.findall('part')
                self.assertEqual('brace', piano.findtext('measure/attributes/part-symbol'))
                for lane, part in enumerate((voice, piano, piano)):
                    for bar, measure in enumerate(part.findall('measure')):
                        sounding = lane not in silent and (bar > 0 or lane != 0)
                        owner = f"[staff='{lane}']" if lane else ''
                        self.assertEqual(3 if sounding else 0, len(measure.findall('note[pitch]' + owner)))
                        self.assertEqual(int(sounding), len(measure.findall(
                            'direction' + owner + '/direction-type/dynamics/ff')))
                        if lane in silent:
                            self.assertEqual(str(4 * DIVISIONS), measure.findtext('note[rest]' + owner + '/duration'))


    def test_uniform_expanded_page_uses_system_braces_without_page_roster_hint(self):
        source = document(opening=False)
        page = source['pages'][0]
        page['printedSystemBraces'] = []
        for index, region in enumerate(page['score']['measures']):
            edges = [region[key] for key in ('left', 'right', 'top', 'bottom')]
            page['printedSystemBraces'].append(dict(firstMeasureIndex=index, measureCount=1,
                staffCount=3, openingBounds=edges, closingBounds=list(edges)))
        voice, piano = self.render(source).findall('part')
        self.assertEqual([3, 3, 3], [len(bar.findall('note[pitch]')) for bar in voice.findall('measure')])
        self.assertEqual([6, 6, 6], [len(bar.findall('note[pitch]')) for bar in piano.findall('measure')])
        self.assertEqual('brace', piano.findtext('measure[1]/attributes/part-symbol'))
        page['printedSystemBraces'][1]['openingBounds'][0] += .01
        self.assertEqual(3, len(self.render(source).findall('part')))

    def test_proved_piano_ownership_survives_a_lower_staff_clef_change(self):
        source = self.optically_braced_document()
        page = source['pages'][0]
        for note in page['score']['notes']:
            if note['measureIndex'] == 1 and note['staffIndex'] == 2:
                note['clefBottomDiatonic'] = 30
        voice, piano = self.render(source).findall('part')
        self.assertEqual([0, 3, 3], [len(bar.findall('note[pitch]')) for bar in voice.findall('measure')])
        self.assertEqual([6, 6, 6], [len(bar.findall('note[pitch]')) for bar in piano.findall('measure')])
        self.assertEqual('F', piano.findtext("measure[1]/attributes/clef[@number='2']/sign"))
        self.assertEqual('G', piano.findtext("measure[2]/attributes/clef[@number='2']/sign"))
        page.pop('printedSystemBraces')
        self.assertEqual(3, len(self.render(source).findall('part')))

    def test_missing_and_stale_braces_cannot_join_parts(self):
        from sheet_music_recognition.staff_layout import has_accompaniment, retain
        for mutation in ('missing', 'changed-measure', 'incorrect-count'):
            with self.subTest(mutation=mutation):
                source = retain(self.optically_braced_document())
                page = source['pages'][0]
                if mutation == 'missing':
                    page['printedSystemBraces'].pop()
                elif mutation == 'changed-measure':
                    page['score']['measures'][1]['left'] += .01
                else:
                    page['printedSystemBraces'][1]['staffCount'] = 2
                self.assertFalse(has_accompaniment(source))
                self.assertEqual(3, len(self.render(source).findall('part')))

    def test_printed_braces_bind_the_same_playback_lane(self):
        from sheet_music_recognition.staff_layout import playback, retain
        source = retain(self.optically_braced_document())
        played, mixed = playback(source)
        self.assertTrue(mixed)
        events = played['pages'][0]['events']
        self.assertEqual([(3, 1), (3, 2), (3, 0), (3, 1)],
                         [events[i]['_logicalStaff'] for i in (0, 3, 6, 9)])
        self.assertEqual([2, 2, 3, 3], [events[i]['staffCount'] for i in (0, 3, 6, 9)])


def multipage(boundary=False, gapped=False):
    template=document()['pages'][0]
    rows=((0,), (1, 2), (0, 1), (2,))
    pages=[]
    number=1
    for i, indices in enumerate(rows):
        notes, events, measures=[], [], []
        for j, source in enumerate(indices):
            region=template['score']['measures'][source]
            top=.1+.24*j
            delta=top-region['top']
            measures.append(dict(region, top=top, bottom=region['bottom']+delta))
            for note, event in zip(template['score']['notes'],template['events'],strict=True):
                if note['measureIndex'] != source:
                    continue
                notes.append(dict(note,measureIndex=j,pageY=note['pageY']+delta))
                events.append(dict(event,measureIndex=j,sourceNoteIndex=len(notes)-1,
                                   startBeat=event['startBeat']+4*(j-source)))
        index=i+(gapped and i>=2)
        origin=dict(documentSha256=('b' if boundary and i>=2 else 'a')*64,
                    physicalPageIndex=index,physicalPageCount=5 if gapped else 4,
                    width=801,height=1198,rasterSha256=str(i+1)*64,labelsSha256=str(i+5)*64)
        pages.append(dict(measureBeats=[4]*len(indices),events=events,sourcePage=index+1,
                          score=dict(notes=notes,measures=measures,firstMeasureNumber=number,
                                     clockContextSource=dict(origin=origin))))
        number+=len(indices)
    return dict(pages=pages)


class MultiPageRosterTests(unittest.TestCase):
    render = MixedStaffLayoutTests.render
    def test_restores_hidden_voice_on_its_original_part_after_return(self):
        root = self.render(multipage())
        self.assertEqual([[0,3,3,0,3,3],[3]*6,[3]*6],
                         [[len(bar.findall('note[pitch]')) for bar in part.findall('measure')]
                          for part in root.findall('part')])

    def test_single_mixed_page_keeps_only_its_bound_accompaniment(self):
        from sheet_music_recognition import staff_layout as layout
        for start, stop in ((0, 4), (0, 3), (2, 4)):
            with self.subTest(start=start, stop=stop):
                full = layout.retain(dict(pages=multipage()['pages'][start:stop]))
                page = full['pages'][2-start]
                selected = dict(full, pages=[page])
                self.assertFalse(layout.has_accompaniment(dict(pages=[page])))
                played, eligible = layout.playback(selected)
                self.assertEqual({0}, eligible)
                for event in played['pages'][0]['events']:
                    self.assertEqual((3, 3-event['staffCount']+event['staffIndex']),
                                     layout.sound_staff(event))
                self.assertEqual([[0, 3], [3, 3], [3, 3]],
                                 [[len(m.findall('note[pitch]')) for m in p.findall('measure')]
                                  for p in self.render(selected).findall('part')])
                for field in ('rasterSha256', 'documentSha256'):
                    edited = copy.deepcopy(selected)
                    edited['pages'][0]['score']['clockContextSource']['origin'][field] = 'f'*64
                    self.assertFalse(layout.has_accompaniment(edited))
                edited = copy.deepcopy(selected)
                edited['pages'][0]['score']['notes'][0]['staffIndex'] = 1
                self.assertFalse(layout.has_accompaniment(edited))
                uniform = full["pages"][-1 if stop == 4 else 0]
                self.assertFalse(layout.has_accompaniment(dict(full, pages=[uniform])))

    def test_selected_expanded_opening_needs_verified_neighbor_ownership(self):
        from sheet_music_recognition import staff_layout as layout
        full = layout.retain(multipage())
        selected = dict(full, pages=full['pages'][1:3])
        self.assertFalse(layout.has_accompaniment(dict(pages=selected['pages'])))
        played, eligible = layout.playback(selected)
        self.assertEqual({0, 1}, eligible)
        self.assertEqual((3, 1), layout.sound_staff(played['pages'][1]['events'][0]))
        self.assertEqual([[3,3,0,3],[3]*4,[3]*4],
                         [[len(bar.findall('note[pitch]')) for bar in part.findall('measure')]
                          for part in self.render(selected).findall('part')])
        for key in ('rasterSha256', 'documentSha256'):
            stale = copy.deepcopy(selected)
            stale['pages'][0]['score']['clockContextSource']['origin'][key] = 'f'*64
            self.assertFalse(layout.has_accompaniment(stale))

    def test_gap_blocks_inference_but_independently_proved_works_keep_theirs(self):
        for boundary,gapped in ((True, False),(False, True)):
            with self.subTest(boundary=boundary,gapped=gapped):
                root = self.render(multipage(boundary,gapped))
                first = [len(part.findall('measure[1]/note[pitch]')) for part in root.findall('part')]
                self.assertEqual([0,3,3] if boundary else [3,3,0], first)
                if boundary:
                    # The first work is independently proved. The foreign work
                    # still cannot inherit that assignment at its own opening.
                    foreign = [len(part.findall('measure[4]/note[pitch]')) for part in root.findall('part')]
                    self.assertEqual([0,3,3], foreign)


class LogicalRosterPerformanceTests(unittest.TestCase):
    def test_opening_piano_level_follows_the_staff_when_voice_enters(self):
        from sheet_music_recognition.midi import performed_document
        from sheet_music_recognition.staff_layout import retain

        source = document()
        page = source['pages'][0]
        page['totalBeats'] = 12
        for event in page['events']:
            event['tiedFromPrevious'] = False
        page['score']['dynamicChanges'] = [dict(measureIndex=0, positionInMeasure=0,
            staffCount=2, staffIndex=0, direction=0, decibels=6)]
        certified = retain(source)
        self.assertEqual('voice-over-piano', certified['logicalStaffLayout']['model'])
        before = copy.deepcopy(certified)
        played, _, _ = performed_document(certified)
        self.assertEqual(before, certified)
        self.assertEqual([(3, 1, 0., 0., 6, 6)], played['_dynamicCurves'])
        notes = played['pages'][0]['events']
        self.assertEqual((3, 1), notes[0]['_logicalStaff'])
        self.assertEqual((2, 0), (notes[0]['staffCount'], notes[0]['staffIndex']))
        incoming = next(note for note in notes if note['measureIndex'] == 1 and note['staffIndex'] == 1)
        self.assertEqual((3, 1), incoming['_logicalStaff'])
        voice = next(note for note in notes if note['measureIndex'] == 1 and note['staffIndex'] == 0)
        self.assertEqual((3, 0), voice['_logicalStaff'])

    def test_braced_piano_keeps_its_tie_when_the_other_printed_staves_are_silent(self):
        from sheet_music_recognition.midi import performance_events
        from sheet_music_recognition.staff_layout import has_accompaniment

        source = MixedStaffLayoutTests.optically_braced_document()
        page = source['pages'][0]
        selected = [(n, e) for n, e in zip(page['score']['notes'], page['events'], strict=True)
                    if (e['measureIndex'], e['staffIndex'], e['startBeat']) in ((0, 0, 0), (1, 1, 4))]
        page['score']['measures'] = page['score']['measures'][:2]
        page['printedSystemBraces'] = page['printedSystemBraces'][:2]
        page['measureBeats'], page['totalBeats'] = [4, 4], 8
        page['score']['notes'] = [n for n, _ in selected]
        page['events'] = [dict(e, sourceNoteIndex=i, startBeat=3+i, tiedFromPrevious=i == 1)
                          for i, (_, e) in enumerate(selected)]
        self.assertTrue(has_accompaniment(source))
        _, events, _ = performance_events(source)
        self.assertEqual(1, sum(1 for _, _, message in events if message[0] & 0xf0 == 0x90 and message[2]))
        page['printedSystemBraces'][1]['openingBounds'][0] += .01
        self.assertFalse(has_accompaniment(source))

    def test_tie_merges_the_same_piano_staff_across_the_roster_change(self):
        from sheet_music_recognition.midi import performance_events

        score = document()
        page = score['pages'][0]
        page['totalBeats'] = 12
        for event in page['events']:
            event['tiedFromPrevious'] = False
        page['events'][2]['startBeat'] = 3
        incoming = next(event for event in page['events'] if event['measureIndex'] == 1
                        and event['staffIndex'] == 1 and event['startBeat'] == 4)
        incoming.update(midi=66, tiedFromPrevious=True)
        ppq, messages, _ = performance_events(score)
        attacks = [(tick / ppq, message[1]) for tick, _, message in messages
                   if message[0] & 0xf0 == 0x90 and message[2]]
        self.assertIn((3, 66), attacks)
        self.assertIn((4, 72), attacks)
        self.assertNotIn((4, 66), attacks)

    def test_stale_layout_and_supplied_performance_tags_are_rejected(self):
        from sheet_music_recognition.staff_layout import has_accompaniment, playback, retain

        edited = document(spaced=False)
        edited['logicalStaffLayout'] = retain(document())['logicalStaffLayout']
        edited['pages'][0]['events'][0]['_logicalStaff'] = (3, 2)
        self.assertFalse(has_accompaniment(edited))
        played, mixed = playback(edited)
        self.assertFalse(mixed)
        self.assertNotIn('_logicalStaff', played['pages'][0]['events'][0])


class EntranceCaptionTest(unittest.TestCase):
    def test_overhead_voice_caption_needs_both_brace_and_source(self):
        from hashlib import sha256
        from sheet_music_recognition import clock_context
        from tests.test_part_pitch import page
        for variant in ('confirmed', 'spread', 'stacked', 'wrongPlane', 'foreignSize', 'rotated', 'tilted', 'invalidEdge', 'stale', 'duplicate', 'misplaced', 'unbraced', 'foreign', 'rival'):
            with self.subTest(variant=variant):
                doc = (MixedStaffLayoutTests.spread_document() if variant in ('spread', 'stacked', 'wrongPlane', 'foreignSize', 'rotated', 'tilted', 'invalidEdge')
                       else MixedStaffLayoutTests.optically_braced_document())
                p = doc['pages'][0]
                s = p['score']
                template = page('VOICE')
                p.update(sourcePage=2 if variant == 'foreign' else 1,
                         width=template['width'], height=template['height'])
                context = clock_context.unavailable(len(s['notes']), len(s['measures']), 0)
                context['origin'] = template['score']['clockContextSource']['origin']
                word = dict(template['score']['clockContextSource']['partWords'][0],
                            system=-1, firstMeasure=-1, measureAfterLast=-1,
                            canonicalPart='voice', role='OUTSIDE_PART_SLOT', status='OBSERVATION',
                            sampledMembers=0, sampledSha256='',
                            textSha256=sha256(b'bad' if variant == 'stale' else b'VOICE').hexdigest(),
                            bounds=dict(left=.1 if variant != 'misplaced' else .14,
                                        right=.18, top=.33, bottom=.35))
                if variant in ('stacked', 'wrongPlane', 'foreignSize', 'rotated', 'tilted', 'invalidEdge'):
                    p['width'], p['height'] = 1500, 980
                    layout = p['pageLayout']
                    layout.update(analysisWidth=1024, analysisHeight=512 if variant != 'foreignSize' else 520)
                    layout['regions'][1].update(turns=0, top=.05 if variant != 'wrongPlane' else .1, bottom=.75)
                    if variant == 'rotated':
                        layout['regions'][1]['turns'] = 1
                    if variant == 'tilted':
                        layout['regions'][1]['plane'] = [1]
                    if variant == 'invalidEdge':
                        layout['regions'][1]['right'] = float('nan')
                if variant == 'spread':
                    word['bounds'] = dict(left=.55, right=.63, top=.08, bottom=.10)
                context['partWords'] = [word, dict(word, ordinal=1)] if variant == 'duplicate' else [word]
                if variant == 'rival':
                    context['partWords'].append(dict(word, ordinal=1, text='of', canonicalPart='',
                                                     textSha256=sha256(b'of').hexdigest()))
                s['clockContextSource'] = context
                if variant == 'unbraced':
                    del p['printedSystemBraces']
                root = MixedStaffLayoutTests().render(doc)
                names = [e.text for e in root.findall('part-list/score-part/part-name')]
                self.assertEqual(variant in ('confirmed', 'spread', 'stacked'), 'VOICE' in names)
                if variant in ('confirmed', 'spread', 'stacked'):
                    self.assertEqual(['VOICE', None], names)
