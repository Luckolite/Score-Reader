# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Exercise javac with source paths exceeding Windows' process argument limit."""
import importlib.util
import subprocess
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location('argument_build_java', ROOT / 'scripts/build_java.py')
build_java = importlib.util.module_from_spec(spec)
spec.loader.exec_module(build_java)


class JavaBuildArgumentsTest(unittest.TestCase):
    def test_long_source_list_with_spaces_compiles_every_fingerprinted_source(self):
        with tempfile.TemporaryDirectory(prefix='javac arguments ') as folder:
            root = Path(folder)
            source = root / ('source snapshots # quoted ' + 'a' * 65)
            source.mkdir()
            classes = root / 'compiled classes # output'
            classes.mkdir()
            sources = []
            for index in range(300):
                path = source / ('GeneratedControl%03d.java' % index)
                path.write_text('public class %s {}\n' % path.stem, encoding='utf-8')
                sources.append(path)
            # The original inline command cannot be created by Windows.
            inline = [build_java.jdk_tool('javac'), '--release', '17', '-encoding',
                      'UTF-8', '-d', str(classes), *map(str, sources)]
            self.assertGreater(len(subprocess.list2cmdline(inline)), 32767)
            build_java.compile_sources(sources, classes, root / 'compiler arguments.txt')
            self.assertEqual({path.stem for path in sources},
                             {path.stem for path in classes.glob('*.class')})
            for path in classes.glob('*.class'):
                self.assertEqual(path.read_bytes()[:8], b'\xca\xfe\xba\xbe\x00\x00\x00\x3d')


    def test_rebuild_drops_removed_classes_and_preserves_last_good_jar(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            for relative, content in {
                'LICENSE': 'test license',
                'NOTICE': 'test notice',
                'java/assets/Bravura.otf': '',
                'java/src/main/resources/io/github/luckolite/interpreter/glyphs/manifest.json': '{"files":[]}',
                'models/score-reader-v4-segmentation-float16.tflite': '',
                'models/paper_field_v1.onnx': '',
                'models/printed-score-v11.onnx': '',
                'examples/scale.png': '',
            }.items():
                path = root / relative
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(content, encoding='utf-8')
            source = root / 'java/src/main/java/io/github/luckolite/interpreter/Main.java'
            source.parent.mkdir(parents=True)
            declaration = 'package io.github.luckolite.interpreter; public class Main'
            source.write_text(declaration + ' { static class Removed {} }', encoding='utf-8')
            target = root / 'src/sheet_music_recognition/score-reader-core.jar'
            removed = 'io/github/luckolite/interpreter/Main$Removed.class'
            build_java.main(root)
            with ZipFile(target) as jar:
                self.assertIn(removed, jar.namelist())

            source.write_text(declaration + ' {}', encoding='utf-8')
            build_java.main(root)
            with ZipFile(target) as jar:
                self.assertNotIn(removed, jar.namelist())
            good = target.read_bytes()

            source.write_text(declaration + ' { broken', encoding='utf-8')
            with self.assertRaises(subprocess.CalledProcessError):
                build_java.main(root)
            self.assertEqual(good, target.read_bytes())
            self.assertEqual([], list((root / 'build').glob('score-reader-core-*')))


if __name__ == '__main__':
    unittest.main()
