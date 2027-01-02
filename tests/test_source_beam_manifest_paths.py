# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Original binary fixture manifests use the same relative paths on every OS."""
import hashlib
from pathlib import Path, PurePosixPath
import unittest
from zipfile import ZipFile


class SourceBeamManifestPathsTest(unittest.TestCase):
    def test_original_raster_bytes_and_classpath_names(self):
        fixtures = Path(__file__).resolve().parents[1] / 'java/src/test/fixtures'
        # Hash uncompressed bytes so repacking with a different ZIP tool is harmless.
        for name, count, expected in (
            ('source-beams.zip', 209, 'dc9b4d74706de44ff2a401538db3594f63136f42cf8cabb5673d682d3e7ebd03'),
            ('boxed-rehearsal-frames.zip', 153, '59d70afce964c4bce0c751e88aac1d4f5098f9c4ec9637bca9d5090efd3138ee'),
        ):
            with self.subTest(archive=name), ZipFile(fixtures / name) as archive:
                self.assertEqual(len(set(archive.namelist())), count)
                self.assertEqual(len(archive.namelist()), count)
                digest = hashlib.sha256()
                for member in sorted(archive.namelist()):
                    digest.update(member.encode('utf-8') + b'\0')
                    digest.update(archive.read(member))
                self.assertEqual(digest.hexdigest(), expected)

    def test_every_binary_reference_is_portable_and_present(self):
        root = Path(__file__).resolve().parents[1] / 'java/src/test/resources/source-beams'
        archive = root.parents[1] / 'fixtures/source-beams.zip'
        with ZipFile(archive) as scenes:
            entries = set(scenes.namelist())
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
