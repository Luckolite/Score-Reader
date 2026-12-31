# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import TestCase
from xml.etree import ElementTree

from sheet_music_recognition.clock_context import unavailable
from sheet_music_recognition.musicxml import write_musicxml


class PrintedMeterMusicXmlTest(TestCase):
    def test_repeated_meter_requires_an_unambiguous_bounded_reading(self):
        digest = "a" * 64
        bars = [dict(left=.1 + i*.2, top=.1, right=.3 + i*.2, bottom=.2) for i in range(3)]
        changes = [dict(measureIndex=bar, numerator=2, denominator=4) for bar in (0, 2)]
        context = unavailable(0, 3, 0)
        context["origin"].update(width=160, height=120, rasterSha256=digest, labelsSha256=digest)
        witness = dict(ordinal=0, measure=2, text="2/4", numerator=2, denominator=4,
                       bounds=dict(left=90, top=12, right=100, bottom=34), firstLine=13,
                       gap=5, votes=1, sampledMembers=30, sampledSha256=digest,
                       route="READER_BOUNDED", originalProducerAccepted=True, status="OBSERVATION")
        score = dict(measures=bars, meterChanges=changes, clockContextSource=context)
        page = dict(score=score, measureBeats=[2, 2, 2], events=[
            dict(startBeat=i*2, durationBeats=2, midi=60+i) for i in range(3)])
        cases = [
            ([witness], [0, 2]),
            ([], [0]),
            ([dict(witness, status="CONTRARY")], [0]),
            ([witness, dict(witness, ordinal=1, text="3/4", numerator=3)], [0]),
        ]
        with TemporaryDirectory() as scratch:
            for rows, expected in cases:
                with self.subTest(rows=rows):
                    context["meters"] = rows
                    path = Path(scratch) / "meter.musicxml"
                    write_musicxml(dict(pages=[page]), path)
                    measures = ElementTree.parse(path).findall("part/measure")
                    self.assertEqual(3, len(measures))
                    self.assertEqual(expected, [i for i, bar in enumerate(measures)
                                                if bar.find("attributes/time") is not None])

    def test_time_sign_requires_accepted_graphic_witness(self):
        digest = 'a' * 64
        context = unavailable(0, 1, 0)
        context['origin'].update(width=160, height=120, rasterSha256=digest, labelsSha256=digest)
        score = dict(measures=[dict(left=.1, top=.1, right=.9, bottom=.8)], clockContextSource=context)
        page = dict(score=score, measureBeats=[4],
                    events=[dict(startBeat=0, durationBeats=4, midi=60)])
        with TemporaryDirectory() as scratch:
            for n, glyph, symbol in [(2, '\U0001d135', 'cut'), (4, '\U0001d134', 'common')]:
                witness = dict(ordinal=0, measure=0, text=glyph, numerator=n, denominator=n,
                               bounds=dict(left=14, top=14, right=27, bottom=54), firstLine=14,
                               gap=10, votes=2, sampledMembers=30, sampledSha256=digest,
                               route='READER_BOUNDED', originalProducerAccepted=True, status='OBSERVATION')
                digits = dict(witness, ordinal=1, text=f'{n}/{n}')
                cases = [([witness], symbol), ([], None), ([digits], None),
                         ([witness, digits], None), ([dict(witness, votes=1)], None),
                         ([dict(witness, originalProducerAccepted=False)], None),
                         ([dict(witness, status='CONTRARY')], None),
                         ([dict(witness, sampledMembers=0)], None),
                         ([dict(witness, text='\U0001d134' if n == 2 else '\U0001d135')], None)]
                for rows, expected in cases:
                    with self.subTest(n=n, rows=rows):
                        score['meterChanges'] = [dict(measureIndex=0, numerator=n, denominator=n)]
                        context['meters'] = rows
                        path = Path(scratch) / 'sign.musicxml'
                        write_musicxml(dict(pages=[page]), path)
                        time = ElementTree.parse(path).find('part/measure/attributes/time')
                        self.assertEqual((str(n), str(n)), (time.findtext('beats'), time.findtext('beat-type')))
                        self.assertEqual(expected, time.get('symbol'))

    def test_inherited_sign_is_not_printed_at_the_unmarked_selection(self):
        context = unavailable(0, 1, 0)
        context['origin'].update(documentSha256='d'*64, physicalPageCount=2, physicalPageIndex=1)
        page = dict(sourcePage=2, initialMeter=[2, 2], measureBeats=[4],
                    openingSignatureContext=dict(documentSha256='d'*64, predecessor=1, meter=[2, 2],
                                                 meterSourcePage=1, meterEvidence=dict(symbol='cut')),
                    score=dict(measures=[dict(left=.1, top=.1, right=.9, bottom=.8)], clockContextSource=context),
                    events=[dict(startBeat=0, durationBeats=4, midi=60)])
        with TemporaryDirectory() as scratch:
            path = Path(scratch) / 'selection.musicxml'
            write_musicxml(dict(pages=[page]), path)
            time = ElementTree.parse(path).find('part/measure/attributes/time')
            self.assertEqual(('2', '2'), (time.findtext('beats'), time.findtext('beat-type')))
            self.assertIsNone(time.get('symbol'))

    def test_document_defaults_keep_clock_but_need_independent_signature_proof(self):
        from unittest.mock import Mock, patch
        from PIL import Image
        from sheet_music_recognition.document import interpret_document
        from sheet_music_recognition import slur_export

        def decode(image, *, key_fifths, meter, **kwargs):
            return dict(score=dict(measures=[{}], notes=[]), measureBeats=[4],
                        initialKeyFifths=key_fifths, initialMeter=list(meter),
                        events=[dict(startBeat=0, durationBeats=4, midi=60)])

        with TemporaryDirectory() as folder:
            source = Path(folder) / 'page.png'
            Image.new('L', (16, 16), 255).save(source)
            path = Path(folder) / 'selection.musicxml'
            for explicit in ({}, {'key_fifths': 0}, {'meter': (4, 4)}, {'meter': (4, 4), 'key_fifths': 0}):
                with self.subTest(options=explicit):
                    doc = interpret_document(Mock(interpret=decode), source, width=2048, **explicit)
                    self.assertEqual((0, [4, 4]), (doc['initialKeyFifths'], doc['initialMeter']))
                    with patch.object(slur_export, 'classify', wraps=slur_export.classify) as review:
                        write_musicxml(doc, path)
                        self.assertEqual(len(explicit) == 2, review.call_args.args[4])
                    attributes = ElementTree.parse(path).find('part/measure/attributes')
                    for field, tag in [('meter', 'time'), ('key_fifths', 'key')]:
                        self.assertEqual(None if field in explicit else 'no',
                                         attributes.find(tag).get('print-object'))

    def test_equal_written_values_end_provisional_display_and_old_guides_keep_their_contract(self):
        score = dict(measures=[{}, {}], meterChanges=[dict(measureIndex=1, numerator=4, denominator=4)],
                     keyChanges=[dict(measureIndex=1, fifths=0)])
        page = dict(score=score, measureBeats=[4, 4],
                    events=[dict(startBeat=0, durationBeats=4, midi=60)])
        doc = dict(pages=[page], initialKeyFifths=0, initialMeter=[4, 4])
        with TemporaryDirectory() as folder:
            path = Path(folder) / 'selection.musicxml'
            for legacy in (True, False):
                write_musicxml(doc if legacy else dict(doc, implicitSignatureDefaults=['key', 'meter']), path)
                for tag in ('key', 'time'):
                    nodes = ElementTree.parse(path).findall('part/measure/attributes/' + tag)
                    self.assertEqual([None] if legacy else ['no', None],
                                     [node.get('print-object') for node in nodes])
