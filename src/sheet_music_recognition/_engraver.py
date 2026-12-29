# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Use the bundled Score-Engraver or cache a newer published release."""
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
from tempfile import TemporaryDirectory
from urllib.request import urlopen
import warnings
from zipfile import ZipFile

from .runtime import java_executable

_REPO = 'Luckolite/Score-Engraver'
_RELEASE = f'https://api.github.com/repos/{_REPO}/releases/latest'
_REMOTE = f'https://github.com/{_REPO}.git'
_MAIN = 'org.scoreengraver.Main'
_BUNDLED_TAG = 'v1.0.1'
_BUNDLED_REVISION = '780c7dcdc804e3ffcf627db86c810a38c1d1b893'
_BUNDLED_JAR = Path(__file__).with_name('score-engraver.jar')


def _run(command, cwd, timeout=180):
    result = subprocess.run(command, cwd=cwd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                            encoding='utf-8', errors='replace', timeout=timeout,
                            env=dict(os.environ, GIT_TERMINAL_PROMPT='0'))
    if result.returncode:
        raise RuntimeError(f'Score-Engraver ({Path(command[0]).name}) failed: {result.stdout[-2000:]}')
    return result.stdout.strip()


def _valid_tag(tag):
    return (isinstance(tag, str) and '..' not in tag
            and re.fullmatch(r'[a-zA-Z0-9][a-zA-Z0-9._+-]{0,99}', tag) is not None)


def _latest():
    with urlopen(_RELEASE, timeout=8) as response:
        release = json.load(response)
    tag = release.get('tag_name') if isinstance(release, dict) else None
    if not _valid_tag(tag):
        raise RuntimeError('Invalid Score-Engraver release tag')
    return tag


def _compile(tag, stage):
    git = shutil.which('git')
    if not git:
        raise RuntimeError('Install Git to fetch Score-Engraver releases')
    javac = Path(java_executable()).with_name('javac.exe' if os.name == 'nt' else 'javac')
    if not javac.is_file():
        raise RuntimeError('Set JAVA_HOME to a JDK 17 or newer to build Score-Engraver')
    checkout = stage / 'checkout'
    _run([git, 'init', '--quiet', checkout], stage)
    _run([git, 'fetch', '--quiet', '--depth=1', '--no-tags', _REMOTE, f'refs/tags/{tag}'], checkout)
    revision = _run([git, 'rev-parse', 'FETCH_HEAD^{commit}'], checkout)
    _run([git, 'checkout', '--quiet', revision, '--', 'src', 'LICENSE', 'NOTICE'], checkout)
    output = stage / 'release'
    output.mkdir()
    _run([javac, '--release', '17', '-encoding', 'UTF-8', '-proc:none', '-sourcepath', 'src',
          '-d', output, 'src/org/scoreengraver/Main.java'], checkout)
    for name in ('LICENSE', 'NOTICE'):
        shutil.copyfile(checkout / name, output / name)
    (output / 'revision').write_text(revision, encoding='ascii')
    return output


def _ready(folder):
    return ((folder / 'org/scoreengraver/Main.class').is_file()
            and (folder / 'revision').is_file())


def _resolve(cache, bundled=None):
    marker = cache / 'current'
    previous = None
    try:
        if marker.is_file():
            cached = marker.read_text(encoding='utf-8').strip()
            if _valid_tag(cached) and _ready(cache / cached):
                previous = cache / cached
    except (OSError, UnicodeError) as error:
        warnings.warn(f'Ignoring unreadable Score-Engraver cache marker: {error}', stacklevel=2)
    if os.environ.get('SCORE_READER_OFFLINE') == '1':
        if previous is None and bundled is None:
            raise RuntimeError('No cached Score-Engraver release. Run one sheet export online first.')
        return previous or bundled
    try:
        tag = _latest()
        if tag == _BUNDLED_TAG and bundled is not None:
            return bundled
        target = cache / tag
        if previous == target:
            return target
        cache.mkdir(parents=True, exist_ok=True)
        with TemporaryDirectory(dir=cache) as temp:
            stage = Path(temp)
            if not _ready(target):
                release = _compile(tag, stage)
                try:
                    release.rename(target)
                except OSError:
                    if not _ready(target):  # Another process can finish the same tag first.
                        raise
            pointer = stage / 'current'
            pointer.write_text(tag, encoding='utf-8')
            pointer.replace(marker)
        return target
    except (OSError, RuntimeError, subprocess.TimeoutExpired, ValueError, KeyError) as error:
        if previous is not None:
            warnings.warn(f'Using cached Score-Engraver {previous.name}. Update failed: {error}', stacklevel=2)
            return previous
        if bundled is not None:
            warnings.warn(f'Using bundled Score-Engraver {_BUNDLED_TAG}. Update failed: {error}', stacklevel=2)
            return bundled
        raise RuntimeError(f'Could not prepare Score-Engraver: {error}') from error


def require_runtime():
    from platformdirs import user_cache_path

    bundled = _BUNDLED_JAR if _BUNDLED_JAR.is_file() else None
    return _resolve(user_cache_path('ScoreReader', appauthor=False) / 'engraver', bundled)


def engrave(runtime, source, result):
    font = result.parent / 'Bravura.otf'
    jar = Path(__file__).with_name('interpreter.jar')
    if jar.is_file():
        with ZipFile(jar) as archive:
            font.write_bytes(archive.read('io/github/luckolite/interpreter/Bravura.otf'))
    else:
        shutil.copyfile(Path(__file__).resolve().parents[2] / 'java/assets/Bravura.otf', font)
    _run([java_executable(), '-Djava.awt.headless=true', '-cp', runtime, _MAIN,
          source, font, result], result.parent)
