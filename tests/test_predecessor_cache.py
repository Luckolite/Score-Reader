# Copyright 2027 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Unselected PDF pages may contribute proof without leaking cached page output."""
from pathlib import Path
import json
import unittest
import zlib

from sheet_music_recognition.document import _predecessor_cache, _save_predecessor
from sheet_music_recognition.ocr import LocalOcr
from sheet_music_recognition.reader import Interpreter
from sheet_music_recognition.signature_context import inherited_declaration, omitted_page_evidence


class PredecessorTests(unittest.TestCase):
    def test_cache_tracks_input_and_runtime(self):
        engine = Interpreter.__new__(Interpreter)
        engine.jar = Path(__file__)
        engine.ocr = LocalOcr.__new__(LocalOcr)
        engine.ocr.engine = object()
        engine.model_sha256 = 'model'
        engine._page_layout = 'auto'
        engine._retry_uncertain = True

        def cache(doc='a', width=None):
            return _predecessor_cache(engine, doc, width, None)

        cache()[1] = 'old'
        self.assertEqual('old', cache()[1])
        self.assertFalse(cache('b'))
        cache()[1] = 'other'
        self.assertFalse(cache(width=2048))
        cache()[1] = 'auto'
        engine._retry_uncertain = False
        self.assertFalse(cache())
        engine.structure_observer = print
        self.assertIsNone(cache())
        engine.structure_observer = None
        engine.ocr = object()
        self.assertIsNone(cache())

    def test_seams_keep_ambiguity_and_do_not_retain_events(self):
        def page(number):
            notes = [dict(measureIndex=0, staffCount=2, staffIndex=i, clefBottomDiatonic=c)
                     for i, c in enumerate((30, 18))]
            return dict(sourcePage=number, events=[object()], score=dict(
                measures=[dict(top=.08, bottom=.16)], notes=notes, keyChanges=[], meterChanges=[]))

        cache = {}
        prior, following = page(1), page(2)
        prior['score']['keyChanges'].append(dict(measureIndex=0, fifths=1))
        prior['score']['notes'].append(dict(measureIndex=0, kind='UNPITCHED'))
        _save_predecessor(cache, 1, prior)
        saved = json.loads(zlib.decompress(cache[1]))
        self.assertNotIn('events', saved)
        self.assertEqual((1, None), omitted_page_evidence(saved, following))
        self.assertEqual(inherited_declaration(prior, 'key', 1), inherited_declaration(saved, 'key', 1))
        saved['score']['keyChanges'].clear()
        self.assertEqual((1, None), omitted_page_evidence(json.loads(zlib.decompress(cache[1])), following))
        prior['score']['notes'][1]['clefBottomDiatonic'] = 27
        _save_predecessor(cache, 1, prior)
        self.assertIsNone(omitted_page_evidence(json.loads(zlib.decompress(cache[1])), following))
        for i in range(2, 72):
            _save_predecessor(cache, i, page(i))
        self.assertEqual(64, len(cache))
        self.assertNotIn(1, cache)
