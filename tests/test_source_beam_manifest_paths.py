# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Original binary fixture manifests use the same relative paths on every OS."""
from pathlib import Path, PurePosixPath
import unittest
from zipfile import ZipFile


class SourceBeamManifestPathsTest(unittest.TestCase):
    def test_every_binary_reference_is_portable_and_present(self):
        root = Path(__file__).resolve().parents[1] / 'java/src/test/resources/source-beams'
        archive = root.parents[1] / 'fixtures/source-beams.zip'
        with ZipFile(archive) as scenes:
            self.assertIsNone(scenes.testzip())
            entries = set(scenes.namelist())
            self.assertEqual(len(entries), len(scenes.namelist()))
        references = set()
        for manifest in sorted([*root.rglob('*.tsv'), *root.rglob('FILES.txt')]):
            for number, line in enumerate(manifest.read_text(encoding='utf-8').splitlines(), 1):
                for value in line.split('\t'):
                    if not value.endswith('.bin'):
                        continue
                    with self.subTest(manifest=str(manifest.relative_to(root)), line=number, path=value):
                        self.assertNotIn('\\', value)
                        self.assertFalse(PurePosixPath(value).is_absolute())
                        entry = (manifest.parent / value).relative_to(root.parent).as_posix()
                        self.assertIn(entry, entries)
                        references.add(entry)
        self.assertTrue(references)
        self.assertEqual(references, entries)


if __name__ == '__main__':
    unittest.main()
