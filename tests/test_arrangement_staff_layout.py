# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""An independently numbered score cannot displace another score's proved parts."""
from collections import Counter
from copy import deepcopy
from fractions import Fraction
from pathlib import Path
import tempfile
import unittest
from xml.etree import ElementTree as ET

from sheet_music_recognition import write_musicxml
from sheet_music_recognition.staff_layout import accompaniment_pages, playback


def page(counts, index, first, document="a"):
    measures, notes, events = [], [], []
    for m, count in enumerate(counts):
        top = .1 + .22 * m
        centers = (.12, .18) if count == 2 else (.12, .22, .28)
        measures.append(dict(left=.1, right=.9, top=top, bottom=centers[-1]+.22*m+.012))
        for lane, center in enumerate(centers):
            role = lane + (count == 2)
            for beat in range(3):
                owner = dict(staffIndex=lane, staffCount=count, measureIndex=m)
                notes.append(dict(owner, clefBottomDiatonic=18 if lane == count-1 else 30,
                                  pageY=center+.22*m))
                events.append(dict(owner, sourceNoteIndex=len(notes)-1, startBeat=m*4+beat,
                                   midi=(75,65,49)[role]+beat, durationBeats=1))
    origin = dict(documentSha256=document*64, physicalPageIndex=index, physicalPageCount=2,
                  width=800, height=1100, rasterSha256=str(index+1)*64, labelsSha256=str(index+5)*64)
    return dict(sourcePage=index+1, measureBeats=[4]*len(measures), events=events,
                score=dict(measures=measures, notes=notes, firstMeasureNumber=first,
                           clockContextSource=dict(origin=origin)))


def attacks(root, first_bar):
    """Count pitch/timing independently of parts on a fixed-measure fixture."""
    values = Counter()
    for part in root.findall('part'):
        for bar, measure in enumerate(part.findall('measure')):
            if bar < first_bar:
                continue
            clock = 0
            divisions = int(measure.findtext("attributes/divisions"))
            for item in measure:
                if item.tag not in ('note', 'backup', 'forward'):
                    continue
                duration = Fraction(int(item.findtext('duration')),divisions)
                if item.tag == 'note' and item.find('pitch') is not None:
                    pitch = dict(C=0,D=2,E=4,F=5,G=7,A=9,B=11)[item.findtext('pitch/step')]
                    key = 12*(int(item.findtext('pitch/octave'))+1)+pitch+int(item.findtext('pitch/alter','0'))
                    values[bar, clock, duration, key] += 1
                clock += -duration if item.tag == 'backup' else duration
    return values


class ArrangementStaffLayoutTests(unittest.TestCase):
    def export(self, doc):
        source = deepcopy(doc)
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder)/"arrangements.musicxml"
            write_musicxml(doc,path)
            root = ET.parse(path).getroot()
        self.assertEqual(source, doc)
        return root

    def test_independent_tail_does_not_invalidate_the_opening_roster(self):
        for later in (page((3,3),1,1),page((3,3),1,0,"b")):
            with self.subTest(context=later['score']['clockContextSource']):
                first = page((2,3,3),0,1)
                doc = dict(pages=[first,later])
                self.assertEqual({0},accompaniment_pages(doc))
                rendered = self.export(doc)
                parts = rendered.findall('part')
                self.assertEqual([0,3,3],[len(p.findall('measure[1]/note[pitch]')) for p in parts])
                # The unrelated arrangement uses the same part, note and rhythm within each lane.
                tail = self.export(dict(pages=[later]))
                for actual, expected in zip(parts,tail.findall('part'),strict=True):
                    actual_notes=[ET.tostring(n) for m in actual.findall('measure')[3:]
                                  for n in m.findall('note[pitch]')]
                    expected_notes=[ET.tostring(n) for n in expected.findall('measure/note[pitch]')]
                    self.assertEqual(expected_notes,actual_notes)
                expected = Counter((offset+e['measureIndex'], e['startBeat']%4,e['durationBeats'],e['midi'])
                                   for offset,p in ((0,first),(3,later)) for e in p['events'])
                self.assertEqual(expected, attacks(rendered,0))
                playback_doc, changed=playback(doc)
                self.assertTrue(changed)
                self.assertEqual((3,1),playback_doc['pages'][0]['events'][0]['_logicalStaff'])
                self.assertNotIn('_logicalStaff', playback_doc['pages'][1]['events'][0])

    def test_dynamics_follow_only_their_own_arrangements_staff_mapping(self):
        from sheet_music_recognition.midi import performed_document

        for mixed_index in (0, 1):
            for restart in (False, True):
                with self.subTest(mixed_index=mixed_index, restart=restart):
                    pages = []
                    expected = []
                    beat = 0
                    for i in range(2):
                        mixed = i == mixed_index
                        # A numbered restart exercises route grouping. A foreign source
                        # without a restart exercises disconnected excerpts in one route.
                        source = page((2,3,3) if mixed else (2,2), i, 1 if restart or i == 0 else 0,
                                      "a" if restart or i == 0 else "b")
                        source['totalBeats'] = 4 * len(source['measureBeats'])
                        for event in source['events']:
                            event['tiedFromPrevious'] = False
                        source['score']['dynamicChanges'] = [dict(measureIndex=0, positionInMeasure=0,
                            staffCount=2, staffIndex=0, direction=0, decibels=6, sharedStaffs=True)]
                        expected.extend((beat, 3 if mixed else 2, lane + int(mixed)) for lane in (0, 1))
                        beat += source['totalBeats']
                        pages.append(source)
                    played, _, _ = performed_document(dict(pages=pages))
                    self.assertCountEqual(expected, [(start, count, staff)
                        for count, staff, start, _, level, _ in played['_dynamicCurves'] if level == 6])

    def test_cannot_combine_page_only_rows_across_a_foreign_origin(self):
        first = page((2,),0,1)
        false_successor = page((3,3),1,2,"b")
        doc = dict(pages=[first,false_successor])
        self.assertFalse(accompaniment_pages(doc))
        self.assertEqual([3,3,0],[len(p.findall('measure[1]/note[pitch]'))
                                 for p in self.export(doc).findall('part')])

    def test_restarts_keep_the_piano_brace_only_if_each_work_proves_the_pair(self):
        from sheet_music_recognition.staff_layout import has_braced_accompaniment
        pages = [page((2, 3, 3), i, 1) for i in range(2)]
        for p in pages:
            p['printedSystemBraces'] = []
            for i, region in enumerate(p['score']['measures']):
                bounds = [region[key] for key in ('left', 'right', 'top', 'bottom')]
                p['printedSystemBraces'].append(dict(firstMeasureIndex=i, measureCount=1,
                    staffCount=2 if i == 0 else 3, openingBounds=bounds, closingBounds=list(bounds)))
        doc = dict(pages=pages)
        self.assertTrue(has_braced_accompaniment(doc))
        voice, piano = self.export(doc).findall('part')
        self.assertEqual([0, 3, 3] * 2, [len(m.findall('note/pitch')) for m in voice.findall('measure')])
        self.assertEqual('brace', piano.findtext('measure/attributes/part-symbol'))
        pages[1]['printedSystemBraces'].pop()
        self.assertFalse(has_braced_accompaniment(doc))

    def test_legacy_events_and_conflicting_retained_note_owners(self):
        from sheet_music_recognition.staff_layout import retain
        for change in ({'staffIndex': 1}, {'sourceNoteIndex': 3}, {'sourceNoteIndex': -1},
                       {'sourceNoteIndex': False}, {'sourceNoteIndex': None}, {'staffCount': 2.0}):
            with self.subTest(change=change):
                doc = retain(dict(pages=[page((2, 3, 3), 0, 1)]))
                self.assertIn('logicalStaffLayout', doc)
                doc['pages'][0]['events'][0].update(change)
                self.assertFalse(accompaniment_pages(doc))
                self.assertNotIn('logicalStaffLayout', retain(doc))
        legacy = page((2, 3, 3), 0, 1)
        for event in legacy['events']:
            del event['sourceNoteIndex']
        self.assertEqual({0}, accompaniment_pages(dict(pages=[legacy])))
