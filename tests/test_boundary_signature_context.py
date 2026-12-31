# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import copy
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import MagicMock, Mock, patch
import xml.etree.ElementTree as ET

from PIL import Image
from sheet_music_recognition.document import interpret_document
from sheet_music_recognition.musicxml import write_musicxml
from sheet_music_recognition.printed_tab_capo import apply_capo
from sheet_music_recognition.trill_performance import bind
from test_boundary_ties import document
from test_printed_tab_capo import page as tab_page


def example(second_page=2):
    doc = document()
    first, second = doc['pages']
    for page in (first, second):
        page['events'][0].update(boundaryTies=0, measureIndex=0)
        page['score'].update(measures=[{}], keyChanges=[], meterChanges=[])
    first['score'].update(keyChanges=[dict(measureIndex=1, fifths=-2)],
                          meterChanges=[dict(measureIndex=1, numerator=6, denominator=8)])
    second.update(totalBeats=3, measureBeats=[3], sourcePage=second_page)
    second['events'][0].update(midi=70, durationBeats=3)
    return doc


def export(doc):
    original = copy.deepcopy(doc)
    with tempfile.TemporaryDirectory() as folder:
        path = Path(folder) / 'signature.musicxml'
        write_musicxml(doc, path)
        bars = ET.parse(path).findall('part/measure')
    if doc != original:
        raise AssertionError('Mutated source signature data')
    return bars


class BoundarySignatureContextTest(unittest.TestCase):
    def test_courtesies_do_not_cross_numbered_restarts_or_empty_pages(self):
        for first in (1, 4, 9, 10, 0):
            doc = example()
            before, after = doc['pages']
            before['score']['firstMeasureNumber'] = 9
            after['score']['firstMeasureNumber'] = first
            _, bar = export(doc)
            if first in (1, 4):
                self.assertIsNone(bar.find('attributes/key'))
                self.assertIsNone(bar.find('attributes/time'))
            else:
                self.assertEqual('-2', bar.findtext('attributes/key/fifths'))
                self.assertEqual('6', bar.findtext('attributes/time/beats'))
        after['sourcePage'] = 3
        doc['pages'].insert(1, dict(sourcePage=2, measureBeats=[], totalBeats=0,
                                    score=dict(measures=[], notes=[]), events=[]))
        _, bar = export(doc)
        self.assertIsNone(bar.find('attributes/key'))
        self.assertIsNone(bar.find('attributes/time'))

    def test_restated_key_and_active_values_remain_authoritative(self):
        from sheet_music_recognition.signature_context import openings
        doc = example()
        before, after = doc['pages']
        before['score']['firstMeasureNumber'] = 9
        before['score']['keyChanges'].insert(0, dict(measureIndex=0, fifths=1))
        after['score']['firstMeasureNumber'] = 1
        self.assertEqual(1, list(openings(doc['pages'], 0))[1][1])
        after['initialKeyFifths'] = 2
        self.assertEqual(2, list(openings(doc['pages'], 0, page_keys=True))[1][1])

    def test_only_ambiguous_unnumbered_openings_need_arrangement_resolution(self):
        from sheet_music_recognition.signature_context import openings
        before, after = example()['pages']
        before['score']['firstMeasureNumber'] = 9
        legacy = dict(sourcePage=2, events=after['events'])
        with patch('sheet_music_recognition.navigation.arrangement_ranges') as resolve:
            self.assertEqual(-2, list(openings([before, legacy], 0))[1][1])
            self.assertEqual(-2, list(openings([before, after], 0))[1][1])
            resolve.assert_not_called()
        tail = dict(sourcePage=3, measureBeats=[4], score=dict(firstMeasureNumber=2))
        with patch('sheet_music_recognition.navigation.arrangement_ranges',
                   return_value=[dict(firstPage=0), dict(firstPage=1)]) as resolve:
            self.assertEqual(0, list(openings([before, after, tail], 0))[1][1])
            resolve.assert_called_once()

    def test_courtesy_signatures_apply_to_next_page_only(self):
        first, second = export(example())
        self.assertEqual('0', first.findtext('attributes/key/fifths'))
        self.assertEqual('4', first.findtext('attributes/time/beats'))
        self.assertEqual('-2', second.findtext('attributes/key/fifths'))
        self.assertEqual('6', second.findtext('attributes/time/beats'))
        self.assertEqual('8', second.findtext('attributes/time/beat-type'))
        self.assertIsNone(second.get('implicit'))
        self.assertEqual('B', second.findtext('note/pitch/step'))
        self.assertEqual('-1', second.findtext('note/pitch/alter'))

    def test_explicit_next_signature_wins_and_gaps_do_not_borrow_courtesies(self):
        doc = example()
        doc['pages'][1]['score'].update(keyChanges=[dict(measureIndex=0, fifths=2)],
                                       meterChanges=[dict(measureIndex=0, numerator=3, denominator=4)])
        _, bar = export(doc)
        self.assertEqual('2', bar.findtext('attributes/key/fifths'))
        self.assertEqual('3', bar.findtext('attributes/time/beats'))
        _, bar = export(example(3))
        self.assertIsNone(bar.find('attributes/key'))
        self.assertIsNone(bar.find('attributes/time'))

    def test_conflicting_terminal_votes_preserve_active_signatures(self):
        doc = example()
        first = doc['pages'][0]['score']
        first['keyChanges'].extend([dict(measureIndex=0, fifths=2), dict(measureIndex=1, fifths=0)])
        first['meterChanges'].append(dict(measureIndex=1, numerator=3, denominator=4))
        _, bar = export(doc)
        self.assertIsNone(bar.find('attributes/key'))
        self.assertIsNone(bar.find('attributes/time'))

    def test_timed_out_retry_leaves_the_next_page_and_source_meter_context_intact(self):
        from contextlib import nullcontext
        from importlib import import_module
        import json
        import subprocess
        from types import SimpleNamespace
        import numpy as np
        from sheet_music_recognition.reader import Interpreter

        engine = Interpreter.__new__(Interpreter)
        engine.jar = "mock.jar"
        engine.model_sha256 = '1' * 64
        engine._validate_decode_context = Mock()
        pixels = np.zeros((64, 64), dtype=np.uint8)
        paper = SimpleNamespace(changed=False, raw_sha256='a' * 64, decoder_sha256='a' * 64)
        engine._prepare_page = Mock(return_value=(pixels, pixels, {}, paper))
        first, second = example()['pages']
        first['score']['firstMeasureNumber'] = 10
        second['score']['firstMeasureNumber'] = 1
        third = copy.deepcopy(second)
        third['score']['firstMeasureNumber'] = 2
        primary = []

        def run(args, pixels):
            index = int(args[args.index('--page-index') + 1])
            self.assertIn('--report-meter-evidence', args)
            self.assertEqual(len(primary), index)
            primary.append(args[2:5])
            Path(args[1]).write_text(json.dumps((first, second, third)[index]), encoding='utf-8')

        pdf = MagicMock()
        pdf.__len__.return_value = 3
        source = pdf.__getitem__.return_value
        source.get_size.return_value = (100, 100)
        source.get_textpage.return_value.get_text_range.return_value = ''
        source.get_textpage.return_value.count_chars.return_value = 0
        source.render.return_value.to_pil.side_effect = lambda: Image.new('L', (64, 64))
        package = 'sheet_music_recognition.'
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'original.pdf'
            path.write_bytes(b'original test input')
            with (patch.dict(sys.modules, {'pypdfium2': Mock(PdfDocument=Mock(return_value=pdf))}),
                  patch(package + 'document._decoder_pipe', return_value=nullcontext((None, run))),
                  patch(package + 'runtime.java_executable', return_value='java'),
                  patch(package + 'runtime.run_page_decoder', side_effect=subprocess.TimeoutExpired('java', 1)) as retry,
                  patch(package + 'pdf_annotations.tuning_header', return_value=None),
                  patch(package + 'pdf_annotations.direction_words', return_value=[]),
                  patch(package + 'pdf_annotations.tab_words', return_value=[]),
                  patch.object(import_module(package + 'inherited_meter'),
                               'decoder_reports_adjacent_meter', return_value=True)):
                result = interpret_document(engine, path, width=64)
        self.assertEqual(3, len(result['pages']))
        self.assertEqual([['4', '4', '0'], ['6', '8', '-2'], ['4', '4', '0']], primary)
        retry.assert_called_once()
        self.assertNotIn('--report-meter-evidence', retry.call_args.args[-1])
        self.assertEqual(['4', '4', '0'], retry.call_args.args[-1][2:5])

    def test_proved_numbered_reset_reuses_prepared_page_for_unresolved_hints(self):
        from sheet_music_recognition.reader import Interpreter

        for mode in ('restart', 'backward', 'adjacent', 'blank', 'both', 'key',
                     'meter', 'error', 'moved', 'renumbered', 'header', 'altered'):
            with self.subTest(mode=mode), tempfile.TemporaryDirectory() as folder:
                path = Path(folder) / 'selection.pdf'
                path.write_bytes(b'original test input')
                pdf = MagicMock()
                pdf.__len__.return_value = 3
                source = pdf.__getitem__.return_value
                source.get_size.return_value = (100, 100)
                source.render.return_value.to_pil.side_effect = lambda: Image.new('L', (64, 64))
                first, middle = example()['pages']
                first['score']['firstMeasureNumber'] = 9
                first['score']['keyChanges'].insert(0, dict(measureIndex=0, fifths=1))
                end = copy.deepcopy(middle)
                current = middle['score']
                current['firstMeasureNumber'] = {'adjacent': 10, 'backward': 4}.get(mode, 1)
                if mode in ('both', 'key'):
                    current['keyChanges'].append(dict(measureIndex=0, fifths=2))
                if mode in ('both', 'meter'):
                    current['meterChanges'].append(dict(measureIndex=0, numerator=3, denominator=4))
                if mode == 'blank':
                    middle = dict(measureBeats=[], events=[], totalBeats=0, score=dict(notes=[], measures=[]))
                engine = Interpreter.__new__(Interpreter)
                engine._decoder_scope = True
                engine._prepare_page = Mock(side_effect=[0, 1, 2])
                engine._validate_decode_context = Mock()
                calls = []

                def decode(self, prepared, meter, key, index, instrument, *, run_decoder=None):
                    assert prepared == index
                    calls.append((index, key, meter))
                    page = copy.deepcopy((first, middle, end)[index])
                    page.update(initialKeyFifths=key, initialMeter=list(meter))
                    if index == 1 and len(calls) == 3:
                        assert run_decoder is not None
                        if mode == 'error':
                            raise RuntimeError('Retry unavailable')
                        if mode == 'moved':
                            page['score']['measures'][0]['left'] = .2
                        if mode == 'renumbered':
                            page['score']['firstMeasureNumber'] = 10
                        if mode == 'header':
                            page['score']['keyChanges'].append(dict(measureIndex=0, fifths=3))
                        if mode == 'altered':
                            page['score']['notes'][0]['staffStep'] = 7
                    return page

                progress = Mock()
                with patch.dict(sys.modules, {'pypdfium2': Mock(PdfDocument=Mock(return_value=pdf))}), \
                        patch.object(Interpreter, '_decode_page', decode):
                    result = interpret_document(engine, path, annotations=[{}, {}, {}], width=64,
                                                meter=(2, 2), key_fifths=-1, progress=progress)
                self.assertEqual(3, engine._prepare_page.call_count)
                self.assertEqual(3, progress.call_count)
                self.assertEqual((1, -2, (6, 8)), calls[1])
                if mode in ('adjacent', 'both', 'blank'):
                    self.assertEqual(3, len(calls))
                else:
                    self.assertEqual((1, 1, (2, 2)), calls[2])
                recovered = mode in ('restart', 'backward', 'key', 'meter')
                self.assertEqual(1 if recovered else -2, result['pages'][1]['initialKeyFifths'])
                key = {'key': 2, 'both': 2, 'adjacent': -2}.get(mode, 1)
                meter = {'meter': (3, 4), 'both': (3, 4), 'adjacent': (6, 8)}.get(mode, (2, 2))
                self.assertEqual((2, key, meter), calls[-1])

    def test_later_printed_number_confirms_one_unnumbered_page_atomically(self):
        import weakref
        from sheet_music_recognition.reader import Interpreter

        for mode in ('match', 'unknown', 'overlap', 'weak', 'gap', 'explicit', 'injected',
                     'timeout', 'moved', 'ornament', 'changed_event', 'changed_clock'):
            with self.subTest(mode=mode), tempfile.TemporaryDirectory() as folder:
                path = Path(folder) / 'selection.pdf'
                path.write_bytes(b'original test input')
                first, middle = example()['pages']
                first['score']['firstMeasureNumber'] = 9
                middle['score']['firstMeasureNumber'] = 0
                following = copy.deepcopy(middle)
                following['score']['firstMeasureNumber'] = {'unknown': 0, 'overlap': 9, 'weak': 4}.get(mode, 2)
                if mode == 'explicit':
                    middle['score'].update(keyChanges=[dict(measureIndex=0, fifths=-1)],
                                           meterChanges=[dict(measureIndex=0, numerator=3, denominator=4)])
                numbers = [1, 2, 4, 5] if mode == 'gap' else [1, 2, 3, 4]
                rows = dict(zip(numbers, (first, middle, following, copy.deepcopy(following))))
                pdf = MagicMock()
                pdf.__len__.return_value = numbers[-1]
                source = pdf.__getitem__.return_value
                source.get_size.return_value = (100, 100)
                source.render.return_value.to_pil.side_effect = lambda: Image.new('L', (64, 64))
                engine = Interpreter.__new__(Interpreter)
                engine._decoder_scope = True
                if mode == 'injected':
                    engine._inprocess_decoder = Mock()
                engine._validate_decode_context = Mock()
                buffers, calls = [], []

                def prepare(*args):
                    frame = Image.new('L', (64, 64))
                    buffers.append(weakref.ref(frame))
                    self.assertLessEqual(sum(ref() is not None for ref in buffers), 2)
                    return frame

                def decode(instance, prepared, meter, key, index, instrument, *, run_decoder=None):
                    self.assertIs(buffers[numbers.index(index + 1)](), prepared)
                    page = copy.deepcopy(rows[index + 1])
                    calls.append((index, run_decoder is not None))
                    page.update(initialKeyFifths=key, initialMeter=list(meter))
                    if run_decoder is not None and index == 2:
                        if mode == 'timeout':
                            raise RuntimeError('isolated decoder unavailable')
                        if mode == 'moved':
                            page['score']['measures'][0]['left'] = .2
                        if mode == 'ornament':
                            page['score']['notes'][0]['articulations'] = 32
                        if mode == 'changed_event':
                            page['events'][0]['sourceNoteIndex'] = 2
                        if mode == 'changed_clock':
                            page['events'][0]['startBeat'] = .5
                    return page

                engine._prepare_page = prepare
                with (patch.dict(sys.modules, {'pypdfium2': Mock(PdfDocument=Mock(return_value=pdf))}),
                      patch.object(Interpreter, '_decode_page', decode)):
                    result = interpret_document(engine, path, width=64, pages=numbers, annotations=[{}] * 4)
                self.assertEqual(4, len(buffers))
                self.assertFalse(any(ref() is not None for ref in buffers))
                self.assertEqual(numbers, [p['sourcePage'] for p in result['pages']])
                retries = [i for i, retry in calls if retry]
                if mode in ('unknown', 'overlap', 'weak', 'gap', 'explicit', 'injected'):
                    self.assertEqual([], retries)
                else:
                    self.assertEqual([1, 2], retries)
                initial = [p['initialKeyFifths'] for p in result['pages']]
                expected = [0, 0, 0, 0] if mode == 'match' else [0, -2, -2, -2]
                if mode == 'explicit':
                    expected = [0, -2, -1, -1]
                self.assertEqual(expected, initial)

    def test_interior_selection_probes_only_the_immediate_source_page(self):
        from sheet_music_recognition.document import _DecoderPipeError
        from sheet_music_recognition.reader import Interpreter

        for mode in ('numbered', 'unnumbered', 'restart', 'changed_staff', 'new_opening',
                     'changed_owner', 'unavailable', 'fully_explicit', 'meter_override',
                     'new_after_final_bar', 'gap', 'pipe_failure'):
            with self.subTest(mode=mode), tempfile.TemporaryDirectory() as directory:
                path = Path(directory) / 'selection.pdf'
                path.write_bytes(b'original test input')
                previous, current = example()['pages']
                before, after = previous['score'], current['score']
                before['measures'] = [{'top': .1}]
                after['measures'] = [{'top': .24 if mode == 'new_opening' else .1}]
                before['firstMeasureNumber'] = 9 if mode == 'numbered' else 0
                after['firstMeasureNumber'] = {'numbered': 10, 'restart': 1}.get(mode, 0)
                for score in (before, after):
                    score['notes'] = [dict(measureIndex=0, staffCount=2, staffIndex=0, clefBottomDiatonic=30),
                                      dict(measureIndex=0, staffCount=2, staffIndex=1, clefBottomDiatonic=18)]
                if mode == 'new_after_final_bar':
                    previous['printedBarlineStyles'] = [dict(measureIndex=0, style='light-heavy')]
                if mode == 'changed_staff':
                    after['notes'][1]['clefBottomDiatonic'] = 30
                if mode == 'fully_explicit':
                    after.update(keyChanges=[dict(measureIndex=0, fifths=2)],
                                 meterChanges=[dict(measureIndex=0, numerator=3, denominator=4)])
                pdf = MagicMock()
                pdf.__len__.return_value = 3
                source = pdf.__getitem__.return_value
                source.get_size.return_value = (100, 100)
                source.get_textpage.return_value.get_text_range.return_value = ""
                source.get_textpage.return_value.count_chars.return_value = 0
                source.render.return_value.to_pil.side_effect = lambda: Image.new('L', (64, 64))
                engine = Interpreter.__new__(Interpreter)
                engine._decoder_scope = True
                engine._validate_decode_context = Mock()
                calls = []

                def prepare(instance, image, width, supplied, **extra):
                    return object()

                def decode(instance, prepared, meter, key, index, instrument, *, run_decoder=None):
                    calls.append((index, tuple(meter), key))
                    if mode == 'pipe_failure' and index == 2 and run_decoder is None:
                        raise _DecoderPipeError('no reusable preview')
                    if index == 1 and mode == 'unavailable':
                        raise RuntimeError('context unavailable')
                    if index == 0 and mode != 'gap':
                        raise AssertionError('scanned past the immediate predecessor')
                    page = copy.deepcopy(previous if index == 1 else current)
                    page.update(initialKeyFifths=key, initialMeter=list(meter))
                    if index == 2 and key and mode == 'changed_owner':
                        page['score']['notes'][0]['staffIndex'] = 1
                    return page

                opts = {'meter': (3, 4), 'key_fifths': 2} if mode == 'meter_override' else {}
                progress = Mock()
                with (patch.dict(sys.modules, {'pypdfium2': Mock(PdfDocument=Mock(return_value=pdf), raw=Mock())}),
                      patch.object(Interpreter, '_prepare_page', prepare),
                      patch.object(Interpreter, '_decode_page', decode)):
                    selected_pages = [1, 3] if mode == 'gap' else [3]
                    doc = interpret_document(engine, path, pages=selected_pages, width=64, progress=progress, **opts)
                self.assertEqual(selected_pages, [page['sourcePage'] for page in doc['pages']])
                self.assertEqual(selected_pages, [call.args[2] for call in progress.call_args_list])
                rows = [index for index, _, _ in calls]
                if mode == 'gap':
                    self.assertEqual([0, 2, 1, 2], rows)
                elif mode == 'pipe_failure':
                    self.assertEqual([2, 2, 1, 2], rows)
                elif mode in ('numbered', 'unnumbered', 'changed_owner'):
                    self.assertEqual([2, 1, 2], rows)
                elif mode in ('fully_explicit', 'meter_override', 'restart'):
                    self.assertEqual([2], rows)
                else:
                    self.assertEqual([2, 1], rows)
                selected = doc['pages'][-1]
                inherited = mode in ('numbered', 'unnumbered', 'gap', 'pipe_failure')
                key = -2 if inherited else opts.get('key_fifths', 0)
                meter = [6, 8] if inherited else list(opts.get('meter', (4, 4)))
                self.assertEqual(key, selected['initialKeyFifths'])
                self.assertEqual(meter, selected['initialMeter'])
                self.assertEqual(0 if mode == 'gap' else key, doc['initialKeyFifths'])
                self.assertEqual([4, 4] if mode == 'gap' else meter, doc['initialMeter'])
                from sheet_music_recognition.signature_context import openings
                if inherited:
                    self.assertEqual(2, selected['openingSignatureContext']['predecessor'])
                    self.assertEqual((-2, (6, 8)), list(openings(doc['pages'], 0, (4, 4)))[-1][1:])
                    selected['sourcePage'] = 4
                    self.assertEqual((0, (4, 4)), next(openings([selected], 0, (4, 4)))[1:])
                else:
                    self.assertNotIn('openingSignatureContext', selected)

    def test_cli_distinguishes_natural_fallback_from_omitted_key(self):
        from sheet_music_recognition import cli

        for key in (None, 0, -2, 3):
            args = ['score-reader', 'selection.pdf', '--pages', '2', '-o', 'score.json']
            if key is not None:
                args.extend(['--key-fifths', str(key)])
            with (self.subTest(key=key), patch.object(sys, 'argv', args),
                  patch.object(cli, 'Interpreter'),
                  patch.object(cli, 'interpret_document', side_effect=StopIteration) as decode):
                with self.assertRaises(StopIteration):
                    cli.main()
                self.assertEqual(key, decode.call_args.kwargs['key_fifths'])

    def test_first_annotated_selection_uses_only_visual_predecessor_evidence(self):
        from sheet_music_recognition.reader import Interpreter

        for options, key, meter in (
            ({}, -2, (6, 8)), (dict(meter=(3, 4)), -2, (3, 4)),
            (dict(key_fifths=0), 0, (6, 8)), (dict(key_fifths=0, meter=(4, 4)), 0, (4, 4)),
            (dict(key_fifths=1), 1, (6, 8)), (dict(key_fifths=1, meter=(3, 4)), 1, (3, 4)),
        ):
            with self.subTest(options=options):
                prior, selected = example()['pages']
                prior['score']['firstMeasureNumber'] = 9
                selected['score']['firstMeasureNumber'] = 10
                supplied = {'words': [{'text': 'mf', 'left': .2, 'right': .3, 'top': .4, 'bottom': .5}]}
                prepared = []
                pdf = MagicMock()
                pdf.__len__.return_value = 2
                source = pdf.__getitem__.return_value
                source.get_size.return_value = (100, 100)
                source.render.return_value.to_pil.side_effect = lambda: Image.new('L', (64, 64))
                engine = Interpreter.__new__(Interpreter)
                engine._decoder_scope = True
                engine._validate_decode_context = Mock()

                def prepare(instance, image, width, annotations, **extra):
                    prepared.append(annotations)
                    return annotations

                def decode(instance, packet, meter, key, index, instrument, **kwargs):
                    self.assertEqual(supplied if index else {}, packet)
                    page = copy.deepcopy(selected if index else prior)
                    page.update(initialKeyFifths=key, initialMeter=list(meter))
                    return page

                with (patch.dict(sys.modules, {'pypdfium2': Mock(PdfDocument=Mock(return_value=pdf))}),
                      patch.object(Path, 'read_bytes', return_value=b'original input'),
                      patch.object(Interpreter, '_prepare_page', prepare),
                      patch.object(Interpreter, '_decode_page', decode)):
                    doc = engine.interpret_document(Path('selection.pdf'), pages=[2], width=64,
                                             annotations=[supplied], **options)
                page, = doc['pages']
                self.assertEqual(2, page['sourcePage'])
                self.assertEqual((key, meter), (doc['initialKeyFifths'], tuple(doc['initialMeter'])))
                self.assertEqual((key, meter), (page['initialKeyFifths'], tuple(page['initialMeter'])))
                self.assertEqual([supplied] if len(options) == 2 else [supplied, {}], prepared)
                source.get_textpage.assert_not_called()

    def test_interior_selection_carries_each_signature_across_verified_seams(self):
        from sheet_music_recognition.reader import Interpreter
        from sheet_music_recognition.signature_context import openings

        from sheet_music_recognition.clock_context import unavailable

        for case in ('cut', 'common', 'digits', 'mixed', 'inferred', 'foreign', 'restart', 'invalid'):
            restart = case == 'restart'
            n, key = (4, 0) if case == 'common' else (2, -2)
            with self.subTest(case=case), tempfile.TemporaryDirectory() as folder:
                path = Path(folder) / 'omitted-score-pages.pdf'
                path.write_bytes(b'original test input')
                pdf = MagicMock()
                pdf.__len__.return_value = 4
                source = pdf.__getitem__.return_value
                source.get_size.return_value = (100, 100)
                source.get_textpage.return_value.get_text_range.return_value = ""
                source.get_textpage.return_value.count_chars.return_value = 0
                source.render.return_value.to_pil.side_effect = lambda: Image.new('L', (64, 64))

                pages = [copy.deepcopy(example()['pages'][1]) for _ in range(4)]
                for page in pages:
                    score = page['score']
                    score.update(firstMeasureNumber=0, measures=[dict(top=.10)], meterChanges=[], keyChanges=[])
                    score['notes'] = [
                        dict(measureIndex=0, staffCount=2, staffIndex=0, clefBottomDiatonic=30),
                        dict(measureIndex=0, staffCount=2, staffIndex=1, clefBottomDiatonic=18),
                    ]
                prior = pages[0]['score']
                prior['meterChanges'] = [dict(measureIndex=0, numerator=n, denominator=n)]
                pages[2]['score']['keyChanges'] = [dict(measureIndex=0, fifths=key)]
                key_read = unavailable(2, 1, len(pages[2]['score'].get('rests', ())))
                key_read['origin'].update(width=90, height=140, rasterSha256='e'*64, labelsSha256='f'*64)
                pages[2]['score']['clockContextSource'] = key_read
                source = unavailable(2, 1, len(prior.get('rests', ())))
                source['origin'].update(width=160, height=120, rasterSha256='a'*64, labelsSha256='b'*64)
                prior['clockContextSource'] = source
                sign = '\U0001d134' if n == 4 else '\U0001d135'
                row = dict(ordinal=0, measure=0, text=sign, numerator=n, denominator=n,
                           bounds=dict(left=105, top=14, right=117, bottom=54), firstLine=14,
                           gap=10, votes=2, sampledMembers=30, sampledSha256='c'*64,
                           route='READER_BOUNDED', originalProducerAccepted=True, status='OBSERVATION')
                source['meters'] = [row]
                if case == 'digits':
                    row['text'] = '2/2'
                elif case == 'mixed':
                    source['meters'].append(dict(row, ordinal=1, text='2/2'))
                elif case == 'inferred':
                    pages[0]['inferredOpeningMeter'] = [2, 2]
                    source['meters'] = []
                elif case == 'foreign':
                    source['origin']['documentSha256'] = 'd'*64
                elif case == 'invalid':
                    row['originalProducerAccepted'] = False
                if restart:
                    pages[2]['score']['firstMeasureNumber'] = 1

                engine = Interpreter.__new__(Interpreter)
                engine._decoder_scope = True
                engine._validate_decode_context = Mock()
                requests = []

                def prepare(instance, image, width, supplied, **extra):
                    return object()

                def decode(instance, prepared, meter, key, index, instrument, *, run_decoder=None):
                    requests.append(index)
                    page = copy.deepcopy(pages[index])
                    page.update(initialKeyFifths=key, initialMeter=list(meter))
                    return page

                with (patch.dict(sys.modules, {'pypdfium2': Mock(PdfDocument=Mock(return_value=pdf), raw=Mock())}),
                      patch.object(Interpreter, '_prepare_page', prepare),
                      patch.object(Interpreter, '_decode_page', decode)):
                    doc = interpret_document(engine, path, pages=[4], width=64)
                expected = [3, 2, 1] if restart else [3, 2, 1, 0]
                self.assertEqual(expected if case == 'common' else expected + [3], requests)
                page, = doc['pages']
                self.assertEqual(4, page['sourcePage'])
                self.assertEqual(key, page['initialKeyFifths'])
                context = page['openingSignatureContext']
                self.assertEqual(3, context['predecessor'])
                self.assertEqual((3, 0, key), (context['keySourcePage'], context['keySourceMeasure'],
                                               context['keyFifths']))
                self.assertEqual('e' * 64, context['keyOrigin']['rasterSha256'])
                if case in ('restart', 'foreign', 'inferred'):
                    self.assertEqual([4, 4], page['initialMeter'])
                    self.assertNotIn('meter', context)
                    self.assertNotIn('meterEvidence', context)
                    continue
                self.assertEqual([n, n], page['initialMeter'])
                self.assertEqual((1, 0), (context['meterSourcePage'], context['meterSourceMeasure']))
                self.assertEqual((key, (n, n)), next(openings([page], 1, (3, 4)))[1:])
                self.assertFalse(page['score']['meterChanges'])
                if case in ('mixed', 'invalid'):
                    self.assertNotIn('meterEvidence', context)
                else:
                    evidence = context['meterEvidence']
                    self.assertEqual(None if case == 'digits' else case, evidence.get('symbol'))
                    self.assertEqual('a' * 64, evidence['rasterSha256'])
                    self.assertEqual(160, evidence['width'])
                    self.assertEqual(105, evidence['bounds']['left'])

    def test_failed_gap_proof_resets_each_axis_to_decode_defaults(self):
        from sheet_music_recognition.reader import Interpreter
        from sheet_music_recognition.signature_context import openings

        for case, wanted, options in (
            ('broken', (0, (4, 4)), {}),
            ('key-dispute', (0, (2, 2)), {}),
            ('meter-dispute', (-1, (4, 4)), {}),
            ('natural-override', (0, (2, 2)), dict(key_fifths=0)),
            ('key-override', (3, (2, 2)), dict(key_fifths=3)),
            ('meter-override', (-1, (6, 8)), dict(meter=(6, 8))),
            ('override', (3, (6, 8)), dict(key_fifths=3, meter=(6, 8))),
            ('unmarked', (2, (3, 4)), {}),
        ):
            with self.subTest(case=case):
                pages = [copy.deepcopy(example()['pages'][1]) for _ in range(3)]
                for i, page in enumerate(pages):
                    page['score'].update(firstMeasureNumber=10+i, measures=[dict(top=.1)])
                first, prior, _ = (p['score'] for p in pages)
                first.update(keyChanges=[dict(measureIndex=0, fifths=2)],
                             meterChanges=[dict(measureIndex=0, numerator=3, denominator=4)])
                if case != 'unmarked':
                    prior.update(keyChanges=[dict(measureIndex=0, fifths=-1)],
                                 meterChanges=[dict(measureIndex=0, numerator=2, denominator=2)])
                if case == 'broken':
                    prior['firstMeasureNumber'] = 21
                elif case == 'key-dispute':
                    prior['keyChanges'].append(dict(measureIndex=0, fifths=1))
                elif case == 'meter-dispute':
                    prior['meterChanges'].append(dict(measureIndex=0, numerator=6, denominator=8))

                def decode(instance, prepared, meter, key, index, instrument, **kwargs):
                    page = copy.deepcopy(pages[index])
                    return dict(page, initialKeyFifths=key, initialMeter=list(meter))

                engine = Interpreter.__new__(Interpreter)
                engine._decoder_scope = True
                engine._validate_decode_context = Mock()
                pdf = MagicMock()
                pdf.__len__.return_value = 3
                source = pdf.__getitem__.return_value
                source.get_size.return_value = (100, 100)
                source.get_textpage.return_value.get_text_range.return_value = ''
                source.get_textpage.return_value.count_chars.return_value = 0
                source.render.return_value.to_pil.side_effect = lambda: Image.new('L', (64, 64))
                with (patch.dict(sys.modules, {'pypdfium2': Mock(PdfDocument=Mock(return_value=pdf), raw=Mock())}),
                      patch.object(Path, 'read_bytes', return_value=b'original input'),
                      patch.object(Interpreter, '_prepare_page', return_value=object()),
                      patch.object(Interpreter, '_decode_page', decode)):
                    doc = interpret_document(engine, Path('selection.pdf'), pages=[1, 3], width=64, **options)
                page = doc['pages'][-1]
                self.assertEqual(wanted, (page['initialKeyFifths'], tuple(page['initialMeter'])))
                self.assertEqual(wanted, list(openings(doc['pages'], doc['initialKeyFifths'],
                                                       tuple(doc['initialMeter'])))[-1][1:])

    def test_disputed_key_does_not_shift_capo_or_ornament_pitch(self):
        for order in [(0, 1), (1, 0)]:
            page = tab_page(3, 1, 3)
            page['score']['keyChanges'] = [dict(measureIndex=0, fifths=k) for k in order]
            doc = dict(initialKeyFifths=0, pages=[page])
            note = page['score']['notes'][0]
            note['staffStep'] = 1
            self.assertEqual(56, apply_capo(doc)['pages'][0]['events'][0]['midi'])
            note.update(staffStep=0, articulations=32)
            page['events'][0].update(staffCount=1, staffIndex=0, measureIndex=0, midi=52)
            self.assertEqual(53, bind(doc)['pages'][0]['events'][0]['_trillUpperMidi'])

    def test_active_conflicts_do_not_become_last_vote_wins(self):
        from sheet_music_recognition.signature_context import openings
        for reverse in (False, True):
            doc = example()
            score = doc['pages'][0]['score']
            score.update(keyChanges=[dict(measureIndex=0, fifths=k) for k in (-1, 2)],
                         meterChanges=[dict(measureIndex=0, numerator=n, denominator=n) for n in (2, 4)])
            if reverse:
                score['keyChanges'].reverse()
                score['meterChanges'].reverse()
            self.assertEqual((0, (4, 4)), list(openings(doc['pages'], 0, (4, 4)))[-1][1:])
            bar, _ = export(doc)
            self.assertEqual('0', bar.findtext('attributes/key/fifths'))
            self.assertEqual('4', bar.findtext('attributes/time/beats'))

    def test_disputed_unnumbered_opening_cannot_prove_the_other_signature(self):
        from sheet_music_recognition.signature_context import omitted_page_evidence

        def page(keys, meters):
            return dict(score=dict(
                measures=[dict(top=.08)],
                notes=[dict(measureIndex=0, staffCount=2, staffIndex=i, clefBottomDiatonic=clef)
                       for i, clef in enumerate((30, 18))],
                keyChanges=[dict(measureIndex=0, fifths=k) for k in keys],
                meterChanges=[dict(measureIndex=0, numerator=n, denominator=d) for n, d in meters]))

        prior = page([-1], [(2, 2)])
        for keys, meters in (([-1, 2], []), ([2, -1], []),
                             ([], [(2, 2), (4, 4)]), ([], [(4, 4), (2, 2)])):
            self.assertIsNone(omitted_page_evidence(prior, page(keys, meters)))
        self.assertEqual((None, (2, 2)), omitted_page_evidence(prior, page([-1, -1], [])))
        self.assertEqual((-1, None), omitted_page_evidence(prior, page([], [(2, 2), (2, 2)])))
        prior['score']['firstMeasureNumber'] = 5
        numbered = page([-1, 2], [])
        numbered['score']['firstMeasureNumber'] = 6
        self.assertEqual((None, (2, 2)), omitted_page_evidence(prior, numbered))

    def test_disputed_active_signature_is_not_a_header_source(self):
        from sheet_music_recognition.signature_context import inherited_declaration
        prior = dict(sourcePage=1, score=dict(measures=[{}], keyChanges=[
            dict(measureIndex=0, fifths=-1), dict(measureIndex=0, fifths=1)]))
        self.assertIsNone(inherited_declaration(prior, 'key', 1))

    def test_decoder_receives_context_only_for_the_intended_page(self):
        pdf = MagicMock()
        pdf.__len__.return_value = 3
        source = pdf.__getitem__.return_value
        source.get_size.return_value = (100, 100)
        source.render.return_value.to_pil.side_effect = lambda: Image.new('L', (64, 64))
        for second, key, meter in ((2, -2, (6, 8)), (3, 0, (4, 4))):
            with self.subTest(second=second), tempfile.TemporaryDirectory() as directory:
                path = Path(directory) / 'mock.pdf'
                path.write_bytes(b'original test input')
                engine = Mock()
                engine.interpret.side_effect = example(second)['pages']
                with patch.dict(sys.modules, {'pypdfium2': Mock(PdfDocument=Mock(return_value=pdf))}):
                    interpret_document(engine, path, pages=[1, second], annotations=[{}, {}], width=64)
                call = engine.interpret.call_args_list[1].kwargs
                self.assertEqual(key, call['key_fifths'])
                self.assertEqual(meter, call['meter'])

    def test_capo_and_trill_follow_the_same_key_across_page_boundaries(self):
        for source in ('initial', 'page', 'active', 'courtesy', 'gap'):
            with self.subTest(source=source):
                first = tab_page(3, 1, 3)
                second = tab_page(5 if source == 'gap' else 4, 2, 3)
                if source == 'page':
                    first['initialKeyFifths'] = 1
                elif source != 'initial':
                    first['score']['keyChanges'] = [dict(measureIndex=int(source != 'active'), fifths=1)]
                doc = dict(initialKeyFifths=int(source == 'initial'), pages=[first, second])
                note = second['score']['notes'][0]
                note['staffStep'] = 1
                expected = 56 if source == 'gap' else 57
                self.assertEqual(expected, apply_capo(doc)['pages'][1]['events'][0]['midi'])
                note.update(staffStep=0, articulations=32)
                second['events'][0].update(staffCount=1, staffIndex=0, measureIndex=0, midi=52)
                self.assertEqual(expected - 3, bind(doc)['pages'][1]['events'][0]['_trillUpperMidi'])
