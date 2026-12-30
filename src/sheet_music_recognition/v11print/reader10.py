# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Single V9 reader, then disjoint score corrections validated against source ink."""

import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path

from .printed import PrintedReader, write_musicxml
from .beams import repair as beams
from .shadows import stem
from . import align

rules = (("align", align), ("beams", beams), ("stem", stem))


def eligible(xml):
    tree = ET.parse(xml)
    return [(label, rule) for label, rule in rules if rule.possible(tree)]


def apply(doc, src, xml):
    for name, rule in eligible(xml):
        fixed = rule.repair(doc, src)
        if fixed is None:
            continue
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "review.musicxml"
            write_musicxml(fixed, path)
            xml.write_bytes(path.read_bytes())
        return name, fixed
    return "retained", doc


class Reader10(PrintedReader):
    def read(self, src, dst):
        doc = super().read(src, dst)
        self.change, result = apply(doc, Path(src), Path(dst))
        return result
