# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Final V9 pipeline. Reuse V8 and the same single checkpoint for every read."""

from .reader9 import RhythmReader, Path, write_musicxml, tempfile
from .rhythm.repair import possible, repair


class PrintedReader(RhythmReader):
    def read(self, src, dst):
        doc = super().read(src, dst)
        self.restored = False
        if not possible(dst):
            return doc
        updated = repair(doc, Path(src))
        if updated is None:
            return doc
        with tempfile.TemporaryDirectory() as folder:
            tmp = Path(folder) / "rests.musicxml"
            write_musicxml(updated, tmp)
            Path(dst).write_bytes(tmp.read_bytes())
        self.restored = True
        return updated
