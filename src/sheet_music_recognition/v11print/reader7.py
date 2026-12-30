# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""V7 printed-page reader. One V6 network reused for low-contrast recovery."""

from pathlib import Path
import tempfile

from .recognize import Reader, write_musicxml
from .tone import _statistics, _prepare
import cv2
import numpy as np
from PIL import Image


def candidate(src):
    if src.suffix.lower() not in (".png", ".jpeg", ".jpg"):
        return None
    with Image.open(src) as im:
        if not (
            128 <= im.height <= im.width * 0.48
            and im.width <= 3072
            and im.mode in ("RGB", "L")
            and im.getexif().get(274, 1) == 1
            and "transparency" not in im.info
            and getattr(im, "n_frames", 1) == 1
        ):
            return None
    g = cv2.imdecode(np.frombuffer(src.read_bytes(), np.uint8), 0)
    if g.min() == g.max():
        return None
    info, cumulative = _statistics(g)
    lo, hi, dark = info
    if not (hi - lo >= 30 or dark >= 115 and hi - dark < 120):
        return None
    if _prepare(g, info, cumulative) is not g:
        return None
    return g


def normalize(g):
    paper = cv2.morphologyEx(g, cv2.MORPH_CLOSE, np.ones((17, 17), "uint8"))
    field = cv2.blur(paper.astype("f"), (25, 25))
    residual = 1 - g / np.maximum(field, 1)
    ink = np.maximum(0, residual - np.median(residual))
    limit = np.percentile(ink, 99.75)
    return np.clip(np.rint(255 * (1 - ink / max(0.1, limit))), 0, 255).astype("uint8")


class PrintReader(Reader):
    def read(self, src, dst):
        src, dst = Path(src), Path(dst)
        g = candidate(src)
        self.decision = "unchanged"
        if g is None:
            return super().read(src, dst)
        with tempfile.TemporaryDirectory() as tmp:
            original = Path(tmp) / "initial.musicxml"
            failure = None
            try:
                doc = super().read(src, original)
            except ValueError as exc:
                if str(exc) not in (
                    "No interpreted measures to export",
                    "MusicXML note duration lies outside the page timeline",
                ):
                    raise
                failure = exc
            if failure is None:
                p = doc["pages"][0]
                if p.get("printedGrandStaff") or not p.get("timingReviewMeasures"):
                    self.decision = "retained"
                    dst.write_bytes(original.read_bytes())
                    return doc
            leveled = Path(tmp) / "leveled.png"
            if not cv2.imwrite(str(leveled), normalize(g)):
                raise OSError("normalization failed")
            self.paper_whitening.uncertain_context = False
            test = Path(tmp) / "recovered.musicxml"
            try:
                alt = self.interpret_document(
                    leveled,
                    width=1280
                    if g.shape[1] < 1024 or (failure is not None and g.shape[1] < 1280)
                    else 2048,
                )
                a = alt["pages"][0]
                eligible = failure is not None or (
                    a.get("printedGrandStaff")
                    and len(a["measureBeats"]) == len(p["measureBeats"])
                    and (
                        not a.get("timingReviewMeasures")
                        or a["initialMeter"] != p["initialMeter"]
                        or a["measureBeats"] != p["measureBeats"]
                    )
                )
                if eligible:
                    write_musicxml(alt, test)
                    dst.write_bytes(test.read_bytes())
                    self.decision = "recovered"
                    return alt
            except ValueError:
                if failure is not None:
                    raise
            if failure is not None:
                raise failure
            self.decision = "abstained"
            dst.write_bytes(original.read_bytes())
            return doc
