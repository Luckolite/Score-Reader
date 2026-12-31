# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
from copy import deepcopy
from hashlib import sha256
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
import xml.etree.ElementTree as ET

from sheet_music_recognition import clock_context, musicxml, printed_staff_labels
from tests.test_part_pitch import page


def entry():
    result = page("Violin")
    score = result["score"]
    source = score["clockContextSource"]
    sample = source["partWords"][0]
    context = clock_context.unavailable(44, 3, 0)
    context["origin"] = source["origin"]
    notes, events, bars = [], [], []
    for system, count in enumerate((3, 4, 4)):
        top = .02 + system * .32
        bars.append(dict(left=.24, right=.94, top=top, bottom=top+.30))
        for staff in range(count):
            role = staff + 4 - count
            text = ("Flute", "Violin", "Viola", "Cello")[role]
            y = top+.04+.07*staff
            context["partWords"].append(dict(
                sample, ordinal=len(context["partWords"]), text=text, system=system,
                firstMeasure=system, measureAfterLast=system+1, textSha256=sha256(text.encode()).hexdigest(),
                canonicalPart=text.lower(), role="PART_LABEL", status="OBSERVATION",
                bounds=dict(left=.03, right=.20, top=y-.012, bottom=y+.012)))
            for beat, (n, e) in enumerate(zip(score["notes"], result["events"])):
                owner = dict(staffIndex=staff, staffCount=count, measureIndex=system)
                notes.append(dict(n, **owner, staffStep=role, pageY=y, clefBottomDiatonic=18 if role == 3 else 30))
                events.append(dict(e, **owner, startBeat=4*system+beat, sourceNoteIndex=len(events),
                                   midi=(64, 65, 67, 48)[role]))
    context['meters'] = [dict(ordinal=0, measure=0, text='\U0001d134', numerator=4, denominator=4,
                              bounds=dict(left=246, top=25, right=263, bottom=51), firstLine=28,
                              gap=6, votes=2, sampledMembers=30, sampledSha256='d' * 64,
                              route='READER_BOUNDED', originalProducerAccepted=True, status='OBSERVATION')]
    score['meterChanges'] = [dict(measureIndex=0, numerator=4, denominator=4)]
    score.update(notes=notes, measures=bars, clockContextSource=context)
    result.update(events=events, measureBeats=[4]*3, totalBeats=12)
    return result


class NamedEntryTest(unittest.TestCase):
    def test_tilted_system_returns_keep_named_parts_and_printed_breaks(self):
        from sheet_music_recognition.staff_layout import system_breaks
        page = entry()
        bars = page['score']['measures']
        bars[0].update(left=.58, right=.94, bottom=.36)
        bars[1].update(right=.52)
        self.assertEqual({1, 2}, system_breaks(page['score'], 3))
        with TemporaryDirectory() as directory:
            path = Path(directory) / 'tilt.musicxml'
            musicxml.write_musicxml(dict(pages=[page]), path)
            xml = ET.parse(path)
        self.assertEqual(['Flute', 'Violin', 'Viola', 'Cello'], [e.text for e in xml.findall('.//part-name')])
        for part in xml.findall('part'):
            self.assertEqual('yes', part.findall('measure')[1].find('print').get('new-system'))
        for change in (dict(right=.6), dict(top=.02), dict(top=.021, bottom=.361), dict(left=None)):
            with self.subTest(change=change):
                changed = [bars[0], dict(bars[1], **change)]
                self.assertFalse(system_breaks(dict(measures=changed), 2))

    def test_repeated_upper_caption_preserves_all_existing_staff_owners(self):
        p = entry()
        before = deepcopy(p)
        self.assertEqual(4, len(printed_staff_labels.upper_entry([p])))
        with TemporaryDirectory() as directory:
            path = Path(directory) / 'entry.musicxml'
            musicxml.write_musicxml(dict(pages=[p]), path)
            xml = ET.parse(path)
        self.assertEqual(['common'] * 4, [t.get('symbol') for t in xml.findall('part/measure/attributes/time')])
        self.assertEqual(['Flute', 'Violin', 'Viola', 'Cello'],
                         [n.text for n in xml.findall('.//part-name')])
        self.assertEqual([[0, 4, 4], [4, 4, 4], [4, 4, 4], [4, 4, 4]],
                         [[len(m.findall('note/pitch')) for m in part.findall('measure')]
                          for part in xml.findall('part')])
        for part, step in zip(xml.findall('part'), 'EFGC'):
            self.assertEqual({step}, {pitch.text for pitch in part.findall('.//pitch/step')})
        self.assertEqual(before, p)

    def test_distinct_owners_require_repeated_aligned_source_observations(self):
        for variant in ('none', 'missing', 'rival', 'duplicate', 'misaligned', 'movement', 'cross', 'one', 'clef', 'stale', 'hash', 'repeat'):
            with self.subTest(variant=variant):
                p = entry()
                words = p['score']['clockContextSource']['partWords']
                if variant == 'none':
                    words.clear()
                if variant == 'missing':
                    words.pop()
                if variant == 'rival':
                    words[3].update(role='UNKNOWN_LABEL_RIVAL', status='UNKNOWN')
                if variant == 'duplicate':
                    for i in (3, 7):
                        words[i].update(text='Violin', canonicalPart='violin',
                                        textSha256=sha256(b'Violin').hexdigest())
                if variant == 'misaligned':
                    words[3]['bounds'].update(top=.33, bottom=.35)
                if variant == 'movement':
                    words[5].update(text='Oboe', canonicalPart='oboe', textSha256=sha256(b'Oboe').hexdigest())
                if variant == 'clef':
                    p['score']['notes'][18]['clefBottomDiatonic'] = 18
                if variant == 'stale':
                    p['events'][0]['staffIndex'] = 1
                if variant == 'hash':
                    words[4]['textSha256'] = '1' * 64
                if variant == 'repeat':
                    p['score']['measures'][2]['top'] = .63
                if variant == 'cross':
                    p['score']['notes'][0]['crossStaffBeam'] = True
                if variant == 'one':
                    words[7].update(text='Fl.', textSha256=sha256(b'Fl.').hexdigest())
                self.assertFalse(printed_staff_labels.upper_entry([p]))


def bound_pages(counts=(3, 4, 4, 3)):
    pages = []
    for physical, count in enumerate(counts):
        p = entry()
        score = p['score']
        system = count - 3
        notes, events, rests = [], [], []
        for n, e in zip(score['notes'], p['events']):
            if n['measureIndex'] != system:
                continue
            if n['positionInMeasure'] == .75:
                rests.append(dict(measureIndex=0, positionInMeasure=.75, pageY=n['pageY'], pageHeight=.02,
                                  staffCount=count, staffIndex=n['staffIndex'], durationBeats=1, kind='LITERAL'))
                continue
            events.append(dict(e, sourceNoteIndex=len(notes), measureIndex=0, startBeat=e['startBeat']%4))
            notes.append(dict(n, measureIndex=0))
        src = score['clockContextSource']
        context = clock_context.unavailable(len(notes), 1, len(rests))
        context['origin'] = dict(src['origin'], physicalPageIndex=physical, physicalPageCount=len(counts))
        context['partWords'] = [dict(w, ordinal=i, system=0, firstMeasure=0, measureAfterLast=1)
                                for i, w in enumerate(w for w in src['partWords'] if w['system'] == system)]
        owner = dict(staffIndex=count-3, staffCount=count, measureIndex=0, positionInMeasure=.25)
        score.update(measures=[score['measures'][system]], notes=notes, rests=rests, firstMeasureNumber=physical+1,
                     clockContextSource=context, dynamicChanges=[dict(owner, direction=0, decibels=-3,
                     endMeasureIndex=0, endPosition=.25)], techniqueChanges=[dict(owner, technique=1)])
        p.update(events=events, measureBeats=[4], totalBeats=4, sourcePage=physical+1)
        pages.append(p)
    return pages


class BoundRoleTest(unittest.TestCase):
    def test_one_bound_decision_for_print_and_playback_in_both_directions(self):
        import json
        from sheet_music_recognition import staff_layout, midi
        original = dict(pages=bound_pages())
        before = deepcopy(original)
        doc = json.loads(json.dumps(staff_layout.retain(original)))
        self.assertEqual('named-upper-entry', doc['logicalStaffLayout']['model'])
        played, eligible = staff_layout.playback(doc)
        self.assertFalse(eligible)
        for p in played['pages']:
            for e in p['events']:
                self.assertEqual((4, (64, 65, 67, 48).index(e['midi'])), staff_layout.sound_staff(e))
        sound, _, _ = midi.performed_document(doc)
        self.assertEqual({(4, 1)}, {(n, i) for n, i, *_ in sound['_dynamicCurves']})
        with TemporaryDirectory() as directory:
            path = Path(directory) / 'entry.musicxml'
            musicxml.write_musicxml(doc, path)
            xml = ET.parse(path)
        self.assertEqual([[0, 3, 3, 0]] + [[3]*4]*3, [[len(m.findall('note/pitch'))
                         for m in part.findall('measure')] for part in xml.findall('part')])
        self.assertEqual(before, original)
        self.assertTrue(staff_layout.named_entry(dict(pages=bound_pages((4, 4, 3)))))

    def test_local_tie_keeps_names_and_playback_lanes(self):
        from sheet_music_recognition import staff_layout as layout
        pages = bound_pages()
        p = pages[1]
        p['score']['notes'][1]['tiedFromPrevious'] = p['events'][1]['tiedFromPrevious'] = True
        doc = layout.retain(dict(pages=pages))
        self.assertEqual(4, len(layout.named_entry(doc)))
        played, _ = layout.playback(doc)
        self.assertEqual((4, 1), layout.sound_staff(played['pages'][0]['events'][0]))
        self.assertEqual((4, 0), layout.sound_staff(played['pages'][1]['events'][1]))
        with TemporaryDirectory() as directory:
            path = Path(directory) / 'entry.musicxml'
            musicxml.write_musicxml(doc, path)
            xml = ET.parse(path)
        self.assertEqual(['Flute', 'Violin', 'Viola', 'Cello'], [e.text for e in xml.findall('.//part-name')])
        self.assertEqual([['start', 'stop'], [], [], []],
                         [[t.get('type') for t in part.findall('.//tie')] for part in xml.findall('part')])
        for issue in ('different', 'seam', 'rest', 'clock', 'boundary', 'ambiguous'):
            changed = deepcopy(pages)
            page = changed[1]
            note = page['score']['notes'][1]
            if issue == 'different':
                note['staffStep'] += 1
            elif issue == 'seam':
                page['score']['notes'][0]['tiedFromPrevious'] = True
                page['events'][0]['tiedFromPrevious'] = True
            elif issue == 'boundary':
                note['boundaryTies'] = 1
            elif issue == 'ambiguous':
                page['score']['notes'][2]['positionInMeasure'] = note['positionInMeasure']
            elif issue == 'rest':
                note['leadingRestBeats'] = .5
            else:
                page['events'][1]['midi'] += 1
            self.assertFalse(layout.named_entry(dict(pages=changed)), issue)

    def test_single_page_selection_keeps_bound_names_and_lanes(self):
        from sheet_music_recognition import staff_layout as layout, midi
        full = layout.retain(dict(pages=bound_pages()))
        for i in range(4):
            first = int(i in (0, 3))
            selected = dict(full, pages=[full['pages'][i]])
            self.assertFalse(layout.named_entry(dict(pages=selected['pages'])))
            self.assertEqual(layout.named_entry(full), layout.named_entry(selected))
            played, _ = layout.playback(selected)
            self.assertEqual({(4, k) for k in range(first, 4)},
                             {layout.sound_staff(e) for e in played['pages'][0]['events']})
            sound, _, _ = midi.performed_document(selected)
            self.assertEqual({(4, 1)}, {(n, j) for n, j, *_ in sound['_dynamicCurves']})
            with TemporaryDirectory() as directory:
                path = Path(directory) / 'selection.musicxml'
                musicxml.write_musicxml(selected, path)
                root = ET.parse(path)
            self.assertEqual(['Flute', 'Violin', 'Viola', 'Cello'], [n.text for n in root.findall('.//part-name')])
            self.assertEqual([0 if first else 3, 3, 3, 3], [len(p.findall('measure/note/pitch')) for p in root.findall('part')])
            edited = deepcopy(selected)
            edited['pages'][0]['score']['clockContextSource']['origin']['physicalPageIndex'] += 1
            self.assertFalse(layout.named_entry(edited))

    def test_bound_neighbor_selections_keep_verified_roles_only(self):
        import json
        from sheet_music_recognition import staff_layout as layout, midi
        full = json.loads(json.dumps(layout.retain(dict(pages=bound_pages()))))
        for first in (0, 2):
            pages = full['pages'][first:first+2]
            self.assertFalse(layout.named_entry(dict(pages=pages)))
            selected = dict(full, pages=pages)
            self.assertEqual(layout.named_entry(full), layout.named_entry(selected))
            played, _ = layout.playback(selected)
            for p in played['pages']:
                for e in p['events']:
                    self.assertEqual((4, (64, 65, 67, 48).index(e['midi'])), layout.sound_staff(e))
            sound, _, _ = midi.performed_document(selected)
            self.assertEqual({(4, 1)}, {(n, i) for n, i, *_ in sound['_dynamicCurves']})
            with TemporaryDirectory() as directory:
                path = Path(directory) / 'selection.musicxml'
                musicxml.write_musicxml(selected, path)
                parts = ET.parse(path).findall('part')
            self.assertEqual([[0, 3] if first == 0 else [3, 0]] + [[3, 3]]*3,
                             [[len(m.findall('note/pitch')) for m in p.findall('measure')] for p in parts])
        for issue in ('wrong', 'stale', 'labels', 'proof', 'reverse', 'gap', 'legacy'):
            with self.subTest(issue=issue):
                d = deepcopy(dict(full, pages=full['pages'][:2]))
                score = d['pages'][0]['score']
                proof = d['logicalStaffLayout']
                if issue == 'wrong':
                    score['clockContextSource']['origin']['documentSha256'] = 'f'*64
                if issue == 'stale':
                    score['rests'][0]['staffIndex'] = 1
                if issue == 'labels':
                    proof['names'][0] = 'Oboe'
                if issue == 'proof':
                    proof['ownershipSha256'] = 'f'*64
                if issue == 'reverse':
                    d['pages'].reverse()
                if issue == 'gap':
                    d['pages'][1] = full['pages'][2]
                if issue == 'legacy':
                    proof.pop('pageKeys')
                self.assertFalse(layout.named_entry(d))
                self.assertNotIn('logicalStaffLayout', layout.retain(d))

    def test_saved_entries_recheck_event_ties_on_full_and_selected_pages(self):
        from sheet_music_recognition import staff_layout as layout
        for issue in ('event-only', 'missing', 'pitch', 'start', 'duration', 'malformed'):
            pages = bound_pages()
            p = pages[1]
            if issue != 'event-only':
                p['score']['notes'][1]['tiedFromPrevious'] = p['events'][1]['tiedFromPrevious'] = True
            full = layout.retain(dict(pages=pages))
            selected = dict(full, pages=pages[:2])
            self.assertEqual(4, len(layout.named_entry(selected)))
            prior, current = p['events'][:2]
            if issue == 'event-only':
                prior['tiedFromPrevious'] = True
            elif issue == 'missing':
                current.pop('tiedFromPrevious')
            elif issue == 'pitch':
                current['midi'] += 1
            elif issue == 'start':
                current['startBeat'] += .25
            elif issue == 'duration':
                prior['durationBeats'] -= .25
            else:
                current.pop('midi')
            for doc in (full, selected):
                with self.subTest(issue=issue, pages=len(doc['pages'])):
                    self.assertFalse(layout.named_entry(dict(pages=doc['pages'])))
                    self.assertFalse(layout.named_entry(doc))
                    self.assertNotIn('logicalStaffLayout', layout.retain(doc))
                    played, _ = layout.playback(doc)
                    self.assertFalse(any('_logicalStaff' in e for p in played['pages'] for e in p['events']))

    def test_retiming_preserves_a_valid_local_tie_in_a_selection(self):
        from sheet_music_recognition import staff_layout as layout
        pages = bound_pages()
        p = pages[1]
        p['score']['notes'][1]['tiedFromPrevious'] = p['events'][1]['tiedFromPrevious'] = True
        full = layout.retain(dict(pages=pages))
        names = layout.named_entry(full)
        self.assertEqual(4, len(names))
        p['events'][0]['durationBeats'] -= .25
        p['events'][1]['startBeat'] -= .25
        pages[0]['events'][0]['durationBeats'] -= .125
        self.assertFalse(layout.named_entry(dict(pages=pages[:2])))
        for doc in (full, dict(full, pages=pages[:2])):
            self.assertEqual(names, layout.named_entry(doc))
            played, _ = layout.playback(doc)
            self.assertEqual((4, 1), layout.sound_staff(played['pages'][0]['events'][0]))

    def test_recheck_retained_roles_after_conflict_or_edit(self):
        from sheet_music_recognition import staff_layout
        for variant in ('foreign', 'gap', 'restart', 'number', 'missing', 'stale', 'rest', 'shared', 'technique'):
            with self.subTest(variant=variant):
                doc = staff_layout.retain(dict(pages=bound_pages()))
                p = doc['pages'][2]
                score = p['score']
                context = score['clockContextSource']
                if variant == 'foreign':
                    context['origin']['documentSha256'] = '3'*64
                if variant == 'gap':
                    p['sourcePage'] = 4
                if variant == 'restart':
                    score['firstMeasureNumber'] = 1
                if variant == 'number':
                    score['firstMeasureNumber'] = 0
                if variant == 'missing':
                    context['partWords'].pop()
                if variant == 'stale':
                    context['partWords'][0]['sampledMembers'] = 0
                if variant == 'rest':
                    score['rests'][0]['staffCount'] = 3
                if variant == 'shared':
                    score['dynamicChanges'][0]['sharedStaffs'] = True
                if variant == 'technique':
                    score['techniqueChanges'][0]['staffIndex'] = 4
                self.assertNotIn('logicalStaffLayout', staff_layout.retain(doc))
                self.assertFalse(any('_logicalStaff' in e for p in staff_layout.playback(doc)[0]['pages']
                                     for e in p['events']))

    def test_silent_measure_keeps_its_named_owner(self):
        from sheet_music_recognition import staff_layout, midi
        for count in (3, 4):
            with self.subTest(count=count):
                pages = bound_pages((count, 4, 4, 3))
                p = pages[0]
                score = p['score']
                bar = score['measures'][0]
                score['measures'] = [dict(bar, right=.57), dict(bar, left=.57)]
                source = score['clockContextSource']
                for word in source['partWords']:
                    word['measureAfterLast'] = 2
                score['rests'] += [dict(r, measureIndex=1, positionInMeasure=.1, durationBeats=4)
                                   for r in score['rests']]
                source.update(measureCount=2, restCount=len(score['rests']))
                p.update(measureBeats=[4, 4], totalBeats=8)
                for later in pages[1:]:
                    later['score']['firstMeasureNumber'] += 1
                    later['score']['dynamicChanges'] = []
                score['dynamicChanges'][0].update(measureIndex=1, endMeasureIndex=1)
                score['techniqueChanges'][0]['measureIndex'] = 1
                doc = staff_layout.retain(dict(pages=pages))
                self.assertEqual('named-upper-entry', doc['logicalStaffLayout']['model'])
                played, _, _ = midi.performed_document(doc)
                self.assertEqual({(4, 1)}, {(n, i) for n, i, *_ in played['_dynamicCurves']})
                score['dynamicChanges'][0]['staffCount'] = 7 - count
                self.assertFalse(staff_layout.named_entry(doc))

    def test_invalid_note_and_event_owners_block_layout(self):
        for bad in (-1, 3, 0.0, False):
            with self.subTest(value=bad):
                p = entry()
                p['events'][0]['measureIndex'] = bad
                if type(bad) is int:
                    p['score']['notes'][0]['measureIndex'] = bad
                self.assertFalse(printed_staff_labels.upper_entry([p]))

    def test_names_survive_full_measure_rests_on_compact_and_expanded_pages(self):
        from sheet_music_recognition import staff_layout
        for count in (3, 4):
            with self.subTest(count=count):
                pages = bound_pages((count, 4, 4, 3))
                p = pages[0]
                score = p['score']
                bar = score['measures'][0]
                score['measures'] = [dict(bar, right=.57), dict(bar, left=.57)]
                source = score['clockContextSource']
                for word in source['partWords']:
                    word['measureAfterLast'] = 2
                score['rests'] += [dict(r, measureIndex=1, positionInMeasure=.5,
                                        durationBeats=4, kind='FULL_MEASURE') for r in score['rests']]
                source.update(measureCount=2, restCount=len(score['rests']))
                p.update(measureBeats=[4, 4], totalBeats=8)
                for later in pages[1:]:
                    later['score']['firstMeasureNumber'] += 1
                doc = staff_layout.retain(dict(pages=pages))
                with TemporaryDirectory() as directory:
                    path = Path(directory) / 'silent.musicxml'
                    musicxml.write_musicxml(doc, path)
                    xml = ET.parse(path)
                self.assertEqual(['Flute', 'Violin', 'Viola', 'Cello'],
                                 [n.text for n in xml.findall('.//part-name')])

    def test_separate_works_need_independent_agreeing_role_evidence(self):
        from sheet_music_recognition import staff_layout
        first, second = bound_pages(), bound_pages()
        for p in second:
            p['score']['clockContextSource']['origin']['documentSha256'] = '3' * 64
        doc = staff_layout.retain(dict(pages=first + second))
        self.assertEqual(['Flute', 'Violin', 'Viola', 'Cello'], list(staff_layout.named_entry(doc).values()))
        played, _ = staff_layout.playback(doc)
        self.assertTrue(all(staff_layout.sound_staff(played['pages'][i]['events'][0]) == (4, 1)
                            for i in (0, 3, 4, 7)))
        with TemporaryDirectory() as directory:
            path = Path(directory) / 'works.musicxml'
            musicxml.write_musicxml(doc, path)
            xml = ET.parse(path)
        self.assertEqual([0, 3, 3, 0] * 2, [len(m.findall('note/pitch')) for m in xml.findall('part[1]/measure')])
        for p in second:
            for word in p['score']['clockContextSource']['partWords']:
                if word['text'] == 'Flute':
                    word.update(text='Oboe', canonicalPart='oboe', textSha256=sha256(b'Oboe').hexdigest())
        self.assertTrue(staff_layout.named_entry(dict(pages=second)))
        self.assertFalse(staff_layout.named_entry(doc))

    def test_rest_alone_verifies_a_repeated_name_only_on_its_own_row(self):
        from sheet_music_recognition import staff_layout
        for count in (3, 4):
            pages = bound_pages((count, 4, 4, 3))
            first = pages[0]
            score = first['score']
            index = count - 2
            score['notes'] = [n for n in score['notes'] if n['staffIndex'] != index]
            first['events'] = [dict(e, sourceNoteIndex=i) for i, e in enumerate(
                e for e in first['events'] if e['staffIndex'] != index)]
            score['clockContextSource']['noteCount'] = len(score['notes'])
            score['rests'][index].update(positionInMeasure=.5, durationBeats=4, kind='FULL_MEASURE')
            doc = staff_layout.retain(dict(pages=pages))
            self.assertEqual('Viola', staff_layout.named_entry(doc).get(2))
            played, _ = staff_layout.playback(doc)
            self.assertEqual((4, 3), staff_layout.sound_staff(played['pages'][0]['events'][-1]))
            with TemporaryDirectory() as directory:
                path = Path(directory) / 'parts.musicxml'
                musicxml.write_musicxml(doc, path)
                xml = ET.parse(path)
            self.assertEqual(['Flute', 'Violin', 'Viola', 'Cello'],
                             [e.text for e in xml.findall('.//part-name')])
            self.assertIsNotNone(xml.find("part[@id='P3']/measure/note/rest[@measure='yes']"))
            for override in (dict(kind='LITERAL'), dict(pageY=.99), dict(staffIndex=0)):
                changed = deepcopy(doc)
                changed['pages'][0]['score']['rests'][index].update(override)
                self.assertFalse(staff_layout.named_entry(changed))
