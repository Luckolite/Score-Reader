# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
import io
import os
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from zipfile import ZipFile

from sheet_music_recognition import _engraver, cli, sheet_pdf


def build(tag, stage):
    release = stage / 'release'
    main = release / 'org/scoreengraver/Main.class'
    main.parent.mkdir(parents=True)
    main.touch()
    (release / 'revision').write_text(tag)
    return release


class SheetPdfTests(unittest.TestCase):
    def setUp(self):
        folder = TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        env = patch.dict(os.environ, SCORE_READER_OFFLINE='0')
        env.start()
        self.addCleanup(env.stop)

    @patch.object(_engraver, '_compile', side_effect=build)
    @patch.object(_engraver, '_latest', side_effect=['v1', 'v1', 'v2', OSError('offline')])
    def test_checks_each_export_and_builds_once_per_release(self, latest, compile_release):
        for version in ('v1', 'v1', 'v2'):
            self.assertEqual(self.root / version, _engraver._resolve(self.root))
        with self.assertWarnsRegex(UserWarning, 'cached Score-Engraver v2'):
            self.assertEqual(self.root / 'v2', _engraver._resolve(self.root))
        self.assertEqual(4, latest.call_count)
        self.assertEqual(2, compile_release.call_count)

    @patch.object(_engraver, '_latest', side_effect=['v1', 'v2'])
    def test_failed_upgrade_preserves_offline_copy(self, latest):
        with patch.object(_engraver, '_compile', side_effect=build):
            first = _engraver._resolve(self.root)
        with patch.object(_engraver, '_compile', side_effect=RuntimeError('build failed')):
            with self.assertWarnsRegex(UserWarning, 'build failed'):
                self.assertEqual(first, _engraver._resolve(self.root))
        os.environ['SCORE_READER_OFFLINE'] = '1'
        self.assertEqual(first, _engraver._resolve(self.root))
        with self.assertRaisesRegex(RuntimeError, 'No cached'):
            _engraver._resolve(self.root / 'empty')
        self.assertEqual(2, latest.call_count)

    def test_corrupt_cache_marker_preserves_bundled_and_online_paths(self):
        marker = self.root / 'current'
        marker.write_bytes(b'\xff')
        bundle = self.root / 'score-engraver.jar'
        bundle.touch()
        with patch.object(_engraver, '_latest', return_value='v2') as latest:
            with patch.dict(os.environ, SCORE_READER_OFFLINE='1'), self.assertWarnsRegex(
                    UserWarning, 'unreadable Score-Engraver cache marker'):
                self.assertEqual(bundle, _engraver._resolve(self.root, bundle))
            latest.assert_not_called()
            self.assertEqual(b'\xff', marker.read_bytes())
            with patch.object(_engraver, '_compile', side_effect=build), self.assertWarnsRegex(
                    UserWarning, 'unreadable Score-Engraver cache marker'):
                self.assertEqual(self.root / 'v2', _engraver._resolve(self.root, bundle))
            self.assertEqual('v2', marker.read_text(encoding='utf-8'))

    def test_invalid_release_metadata_falls_back_to_bundle(self):
        bundle = self.root / 'score-engraver.jar'
        bundle.touch()
        for response in (b'[]', b'{"tag_name":null}', b'{"tag_name":"../outside"}'):
            with self.subTest(response=response), patch.object(
                    _engraver, 'urlopen', return_value=io.BytesIO(response)), self.assertWarnsRegex(
                    UserWarning, 'bundled Score-Engraver'):
                self.assertEqual(bundle, _engraver._resolve(self.root, bundle))

    def test_fresh_install_uses_bundle_offline_and_updates_online(self):
        bundle = self.root / 'score-engraver.jar'
        bundle.touch()
        cache = self.root / 'cache'
        with patch.object(_engraver, '_latest', side_effect=[OSError('offline'), _engraver._BUNDLED_TAG, 'v2']) as latest:
            with patch.dict(os.environ, SCORE_READER_OFFLINE='1'):
                self.assertEqual(bundle, _engraver._resolve(cache, bundle))
            latest.assert_not_called()
            with self.assertWarnsRegex(UserWarning, 'bundled Score-Engraver'):
                self.assertEqual(bundle, _engraver._resolve(cache, bundle))
            self.assertEqual(bundle, _engraver._resolve(cache, bundle))
            self.assertFalse(cache.exists())
            with patch.object(_engraver, '_compile', side_effect=build):
                self.assertEqual(cache / 'v2', _engraver._resolve(cache, bundle))
            with patch.dict(os.environ, SCORE_READER_OFFLINE='1'):
                self.assertEqual(cache / 'v2', _engraver._resolve(cache, bundle))

    @patch.object(sheet_pdf, 'require_runtime', return_value=Path('cache'))
    def test_compressed_score_cli_and_incomplete_result(self, runtime):
        score = self.root / 'source.mxl'
        dest = self.root / 'result.pdf'
        with ZipFile(score, 'w') as archive:
            archive.writestr('META-INF/container.xml',
                             '<container><rootfiles><rootfile full-path="score.xml"/></rootfiles></container>')
            archive.writestr('score.xml', '<score-partwise><part><measure/></part></score-partwise>')
        original = score.read_bytes()

        def render(engine, source, output):
            self.assertEqual(Path('cache'), engine)
            self.assertIn(b'<score-partwise>', source.read_bytes())
            output.write_bytes(b'%PDF-1.4\n%%EOF')

        with patch.object(sheet_pdf, 'engrave', side_effect=render), patch(
                'sys.argv', ['score-reader', str(score), '--sheet-pdf', str(dest), '--layout', 'original']):
            cli.main()
        runtime.assert_called_once()
        with patch.object(sheet_pdf, 'engrave', side_effect=lambda e, s, p: p.write_bytes(b'%PDF-1.4')):
            with self.assertRaisesRegex(RuntimeError, 'incomplete'):
                sheet_pdf.write_sheet_pdf(None, dest, musicxml=score)
        self.assertEqual(b'%PDF-1.4\n%%EOF', dest.read_bytes())
        self.assertEqual(original, score.read_bytes())
