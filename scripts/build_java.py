#!/usr/bin/env python3
# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Build the standalone Java 17 core with the JDK only; no Gradle, Maven or Android SDK."""
import os
import hashlib
import json
import shutil
import subprocess
from tempfile import TemporaryDirectory
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CORE_PATH = Path('src/sheet_music_recognition/score-reader-core.jar')
CORE_JAR = ROOT / CORE_PATH


def resource_snapshots(root=ROOT):
    """Verify every bundled glyph and notice before hashing and packaging exact bytes."""
    resources = root / 'java/src/main/resources'
    glyphs = resources / 'io/github/luckolite/interpreter/glyphs'
    manifest_path = glyphs / 'manifest.json'
    manifest = json.loads(manifest_path.read_text(encoding='utf-8'))
    listed = {row['path']: row for row in manifest['files']}
    snapshots = [(path, path.read_bytes()) for path in sorted(resources.rglob('*')) if path.is_file()]
    actual = {path.relative_to(glyphs).as_posix(): data for path, data in snapshots
              if path.is_relative_to(glyphs) and path != manifest_path}
    if set(actual) != set(listed) or len(listed) != len(manifest['files']):
        raise ValueError('Glyph manifest must account for every bundled template and notice')
    for name, data in actual.items():
        if len(data) != listed[name]['bytes'] or hashlib.sha256(data).hexdigest() != listed[name]['sha256']:
            raise ValueError('Bundled glyph checksum mismatch: ' + name)
    return snapshots


def jdk_tool(name):
    suffix = '.exe' if os.name == 'nt' else ''
    if os.environ.get('JAVA_HOME'):
        path = Path(os.environ['JAVA_HOME']) / 'bin' / (name + suffix)
        if path.is_file():
            return str(path)
    found = shutil.which(name)
    if not found:
        raise SystemExit('Install JDK 17 or newer and set JAVA_HOME (missing ' + name + ')')
    return found


def write_java_arguments(path, arguments):
    """Write a Java launcher or compiler argument file."""
    # Java argument files use their own quoting rules, not shell quoting.
    path.write_text('\n'.join('"' + argument.replace('\\', '\\\\')
                                      .replace('"', '\\"') + '"'
                                      for argument in arguments), encoding='utf-8')


def compile_sources(sources, classes, argument_file):
    """Keep the javac command bounded even in long Windows checkout paths."""
    arguments = ['--release', '17', '-encoding', 'UTF-8', '-d', str(classes),
                 *map(str, sources)]
    write_java_arguments(argument_file, arguments)
    subprocess.run([jdk_tool('javac'), '@' + str(argument_file)], check=True)


def build_core(root, work):
    source_root = root / 'java/src/main/java'
    resource_root = root / 'java/src/main/resources'
    classes = work / 'classes'
    classes.mkdir()
    digest = hashlib.sha256()
    sources = []
    for source in sorted(source_root.rglob('*.java')):
        data = source.read_bytes().replace(b'\r\n', b'\n')
        digest.update(source.name.encode() + b'\0' + data + b'\0')
        snapshot = work / 'source' / source.relative_to(source_root)
        snapshot.parent.mkdir(parents=True, exist_ok=True)
        snapshot.write_bytes(data)
        sources.append(snapshot)
    for source, data in resource_snapshots(root):
        relative = source.relative_to(resource_root)
        digest.update(relative.as_posix().encode() + b'\0' + data + b'\0')
        destination = classes / relative
        destination.parent.mkdir(parents=True, exist_ok=True)
        destination.write_bytes(data)
    meter_font_name = 'io/github/luckolite/interpreter/Bravura.otf'
    meter_font = (root / 'java/assets/Bravura.otf').read_bytes()
    digest.update(meter_font_name.encode() + b'\0' + meter_font + b'\0')
    identity = classes / 'io/github/luckolite/interpreter/native-decoder-sha256.txt'
    identity.parent.mkdir(parents=True, exist_ok=True)
    identity.write_text(digest.hexdigest(), encoding='utf-8')
    (classes / meter_font_name).write_bytes(meter_font)
    compile_sources(sources, classes, work / 'javac-args.txt')
    jar = work / CORE_PATH.name
    subprocess.run([jdk_tool('jar'), '--create', '--file', str(jar), '--main-class',
                    'io.github.luckolite.interpreter.Main', '-C', str(classes), '.',
                    '-C', str(root), 'LICENSE', '-C', str(root), 'NOTICE'], check=True)
    return jar


def main(root=ROOT):
    target = root / CORE_PATH
    data = target.parent / 'data'
    data.mkdir(parents=True, exist_ok=True)
    build = root / 'build'
    build.mkdir(exist_ok=True)
    inputs = (
        'models/score-reader-v4-segmentation-float16.tflite',
        'models/paper_field_v1.onnx',
        'models/printed-score-v11.onnx',
        'LICENSE',
        'NOTICE',
        'examples/scale.png',
    )
    with TemporaryDirectory(prefix='score-reader-core-', dir=build) as folder:
        work = Path(folder)
        jar = build_core(root, work)
        for name in inputs:
            source = root / name
            staged = work / source.name
            shutil.copyfile(source, staged)
        for name in inputs:
            basename = Path(name).name
            (work / basename).replace(data / basename)
        jar.replace(target)
    print(target)


if __name__ == '__main__':
    main()
