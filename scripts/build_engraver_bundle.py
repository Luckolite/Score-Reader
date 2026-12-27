#!/usr/bin/env python3
# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Rebuild the first-run offline engraver from its pinned public release."""
from pathlib import Path
import sys
from tempfile import TemporaryDirectory
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'src'))
from sheet_music_recognition import _engraver


def main():
    with TemporaryDirectory(dir=_engraver._BUNDLED_JAR.parent) as folder:
        stage = Path(folder)
        release = _engraver._compile(_engraver._BUNDLED_TAG, stage)
        revision = (release / 'revision').read_text(encoding='ascii')
        if revision != _engraver._BUNDLED_REVISION:
            raise RuntimeError(f'Unexpected Score-Engraver source revision: {revision}')
        jar = stage / 'score-engraver.jar'
        with ZipFile(jar, 'w') as archive:
            for path in sorted(release.rglob('*')):
                if path.is_file():
                    entry = ZipInfo(path.relative_to(release).as_posix())
                    entry.create_system = 3
                    entry.external_attr = 0o100644 << 16
                    archive.writestr(entry, path.read_bytes(), ZIP_DEFLATED, 9)
        jar.replace(_engraver._BUNDLED_JAR)
        print(f'Bundled Score-Engraver {_engraver._BUNDLED_TAG} ({revision})')


if __name__ == '__main__':
    main()
