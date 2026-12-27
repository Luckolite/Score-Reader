# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""An original printed staff bracket begins at the second attack of a repeated bar."""
import copy
import unittest

from sheet_music_recognition.midi import performance_events
from sheet_music_recognition.navigation import _pass_exclusions
from test_expressive_performance import expression
from test_navigation_midi import direction


def passage(physical=4):
    source = 'printed-second-pass-omission:v1'
    proof = dict(sourceId=source, pageIndex=physical, visualX=.375, staffIndex=0,
                 staffCount=2, printedText="Don’t play 2nd time —")
    mark = dict(eventId=f'{source}:{physical}:0:0', kind='UNRESOLVED_DIRECTION',
                scope='UNRESOLVED', start=dict(measureIndex=0, quarterBeatOffset=0),
                end=dict(measureIndex=1, quarterBeatOffset=0), staffIndex=0, staffCount=2,
                targetEventId='1052770304', evidence=[proof])
    score = dict(expressiveEvents=[mark], notes=[], playbackDirections=[direction(0, 4), direction(1, 5)],
                 clockContextSource=dict(origin=dict(physicalPageIndex=physical)))
    page = dict(sourcePage=physical+1, measureBeats=[4, 4], totalBeats=8, events=[], score=score)
    for i, (staff, onset, pitch) in enumerate([(0, 0, 64), (0, 1, 65), (0, 2, 67), (1, 1, 43), (0, 4, 69)]):
        head = dict(measureIndex=onset//4, staffCount=2, staffIndex=staff, tiedFromPrevious=False)
        score['notes'].append(dict(head, positionInMeasure=(onset % 4 + .5)/4, staffStep=i,
                                   clefBottomDiatonic=18 if staff else 30, writtenAccidental=2,
                                   articulations=[0, 1, 32, 0, 0][i]))
        page['events'].append(dict(head, sourceNoteIndex=i, startBeat=onset, durationBeats=1, midi=pitch))
    return page


class PassOmissionTest(unittest.TestCase):
    def test_exact_second_visit_omits_accent_and_entire_trill_on_one_staff(self):
        for expressive in (False, True):
            page = passage()
            if expressive:
                tempo = expression('TEMPO_MARKING')
                tempo['qualifierText'] = 'adagio'
                tempo['evidence'][0]['printedText'] = 'Adagio'
                page['score']['expressiveEvents'].append(tempo)
            original = copy.deepcopy(page)
            _, rows, _ = performance_events(dict(pages=[page]))
            pitches = [data[1] for _, _, data in rows if data[0] & 240 == 144]
            self.assertEqual([64, 43, 69], pitches[-3:])
            self.assertEqual(1, pitches.count(65))
            self.assertGreater(pitches.count(67), 1)
            self.assertEqual(original, page)

    def test_ambiguous_or_moved_source_cannot_mute(self):
        self.assertEqual({1: (8, 2), 2: (8, 2)}, _pass_exclusions(passage(), 8))
        for path, change in [
                ((), dict(sourcePage=9)),
                (('score', 'clockContextSource', 'origin'), dict(physicalPageIndex=1)),
                (('events', 1), dict(sourceNoteIndex=2)),
                (('events', 1), dict(startBeat=4)),
                (('score', 'notes', 2), dict(positionInMeasure=.375)),
                (('score', 'notes', 1), dict(tiedFromPrevious=True)),
                (('score', 'expressiveEvents', 0, 'evidence', 0), dict(staffIndex=1)),
                (('score', 'expressiveEvents', 0, 'evidence', 0), dict(printedText='play both times'))]:
            with self.subTest(path=path, change=change):
                page = target = passage()
                for key in path:
                    target = target[key]
                target.update(change)
                self.assertFalse(_pass_exclusions(page, 8))

    def test_second_pass_words_follow_the_complete_written_target(self):
        from test_musicxml_detail import export
        from sheet_music_recognition.musicxml import DIVISIONS

        for bottom in (False, True):
            source = 'printed-bottom-note-second-pass:v1' if bottom else 'printed-second-pass-only:v1'
            owner = '1052770304:1,1059061760:2' if bottom else '1052770304,1059061760'
            text = 'Play bottom notes 2nd time only' if bottom else '(2nd time only)'
            for issue in ('valid', 'foreign', 'page', 'missing', 'incomplete'):
                with self.subTest(bottom=bottom, issue=issue):
                    page = passage()
                    mark = page['score']['expressiveEvents'][0]
                    mark.update(eventId=f'{source}:4:0:0', targetEventId=owner,
                                scope='NOTE' if bottom else 'UNRESOLVED')
                    proof = mark['evidence'][0]
                    proof.update(sourceId=source, printedText=text)
                    if issue == 'foreign':
                        proof['staffIndex'] = 1
                    elif issue == 'page':
                        proof['pageIndex'] = 1
                    elif issue == 'missing':
                        mark['targetEventId'] += ',0'
                    elif issue == 'incomplete':
                        mark['targetEventId'] = owner.split(',')[0]
                    expected = issue == 'valid'
                    self.assertEqual({1, 2} if expected else set(), set(_pass_exclusions(page, 0)))
                    root = export(page)
                    written = [(part.get('id'), int(d.findtext('offset', '0')))
                               for part in root.findall('part') for d in part.findall('measure/direction')
                               if d.findtext('direction-type/words') == text]
                    self.assertEqual([('P1', DIVISIONS)] if expected else [], written)
