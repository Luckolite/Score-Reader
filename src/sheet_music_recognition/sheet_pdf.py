# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Optional Score-Engraver PDF export."""
from pathlib import Path
from tempfile import TemporaryDirectory

from ._engraver import engrave, require_runtime
from .musicxml import write_musicxml
from .sheet_layouts import prepare


def write_sheet_pdf(document, path, *, musicxml=None, layout='original', _runtime=None):
    """Engrave locally and replace the destination only after a complete export."""
    path = Path(path).resolve()
    if musicxml is not None and Path(musicxml).resolve() == path:
        raise ValueError('Output must not overwrite the input score')
    path.parent.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(prefix='.score-reader-sheet-', dir=path.parent) as output:
        work = Path(output)
        if musicxml is None:
            musicxml = work / 'score.musicxml'
            write_musicxml(document, musicxml)
        source = prepare(Path(musicxml).resolve(), work / 'layout.musicxml', layout)
        result = work / 'score.pdf'
        engrave(_runtime or require_runtime(), source, result)
        if not result.is_file():
            raise RuntimeError('Score-Engraver did not produce a PDF')
        with result.open('rb') as stream:
            if stream.read(5) != b'%PDF-':
                raise RuntimeError('Score-Engraver returned an invalid PDF')
            stream.seek(max(0, result.stat().st_size - 1024))
            if not stream.read().rstrip().endswith(b'%%EOF'):
                raise RuntimeError('Score-Engraver returned an incomplete PDF')
        result.replace(path)
