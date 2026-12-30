# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Single-checkpoint print reader. Retry only corroborated anomalies."""

import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path

from .reader10 import Reader10, write_musicxml
from .tone_guard import ambiguous
from .tone import prepare_with_context
from .pitch import pulse, repair
from .flags import selector
from .pickup import grace
from . import clockreview as clock
from PIL import Image


def routes(path):
    tree = ET.parse(path)
    return {
        k
        for k, r in [
            ("pitch", repair),
            ("pulse", pulse),
            ("flags", selector),
            ("grace", grace),
            ("clock", clock),
        ]
        if r.possible(tree)
    }


def accept(doc, src, dst, fetch):
    paths = routes(dst)
    if not paths or len(doc["pages"]) != 1:
        return "retained", doc
    p = doc["pages"][0]
    if "pitch" in paths:
        fixed = repair.repair(doc, src)
        if fixed is not None:
            return "pitch", fixed
    if src.suffix.lower() not in (".png", ".jpg", ".jpeg"):
        return "retained", doc
    with Image.open(src) as im:
        if (
            im.width * im.height > 24000000
            or im.mode not in ("L", "RGB")
            or im.getexif().get(274, 1) != 1
            or "transparency" in im.info
            or getattr(im, "n_frames", 1) != 1
        ):
            return "retained", doc
    if "grace" in paths and len(p.get("timingReviewMeasures") or []) >= 2:
        fixed = grace.repair(doc, src)
        if fixed is not None:
            from .verify_grace import verify

            for candidate in (grace.repair(doc, src, fetch("raw")), fixed):
                if candidate is None:
                    continue
                try:
                    verify(candidate["pages"][0])
                except ValueError:
                    continue
                return "grace", candidate
            return "retained", doc
    mode = "compound" if "clock" in paths and clock.compound(p) else "raw"
    review = "clock" in paths and (mode == "compound" or clock.motif(p))
    if not (review or "pulse" in paths or "flags" in paths):
        return "retained", doc
    alt = fetch(mode)
    if not alt or len(alt["pages"]) != 1:
        return "retained", doc
    if review and clock.accept(p, alt["pages"][0], mode):
        return "meter" if mode == "compound" else "rests", alt
    if mode == "raw" and "pulse" in paths:
        fixed = pulse.accepts(doc, alt, src)
        if fixed is not None:
            return "pulse", fixed
    if mode == "raw" and "flags" in paths and selector.choose(doc, alt, src):
        return "flags", alt
    return "retained", doc


def emit(doc, dst):
    if doc["pages"][0].get("crossStaffGrace"):
        grace.export(doc, dst)
    else:
        write_musicxml(doc, dst)


class Reader11(Reader10):
    """Read printed raster files. See recognize.Reader for backend and decoder contracts."""

    def read(self, src, dst):
        src, dst = Path(src), Path(dst)
        doc = super().read(src, dst)
        with tempfile.TemporaryDirectory() as d:

            def fetch(mode):
                prepared, uncertain = prepare_with_context(src, Path(d) / "tone.png")
                if mode == "raw" and prepared == src:
                    return None
                self.paper_whitening.uncertain_context = mode == "raw" or (
                    ambiguous(src, prepared) if uncertain is None else uncertain
                )
                try:
                    if mode == "raw":
                        return self.interpret_document(src)
                    return self.interpret_document(prepared, meter=(6, 8))
                except ValueError as ex:
                    if str(ex) not in (
                        "No interpreted measures to export",
                        "MusicXML note duration lies outside the page timeline",
                    ):
                        raise
                    return None

            self.choice, result = accept(doc, src, dst, fetch)
            if self.choice != "retained":
                test = Path(d) / "candidate.musicxml"
                emit(result, test)
                dst.write_bytes(test.read_bytes())
            if self.structure_observer is not None:
                from .._structure_trace import emit as observe
                observe(self.structure_observer, route="host", disposition="selected", reason=self.choice)
            return result
