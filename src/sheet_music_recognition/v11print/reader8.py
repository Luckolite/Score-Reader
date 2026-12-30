# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Guarded scale correction for large multi-staff systems."""

from pathlib import Path
import tempfile
from collections import Counter
from .reader7 import PrintReader, write_musicxml, Image
from .tone import prepare_path


def _eligible_width(src):
    if src.suffix.lower() not in (".png", ".jpg", ".jpeg"):
        return False
    with Image.open(src) as im:
        return (
            1280 <= im.width < 2048
            and im.height >= im.width * 0.30
            and im.getexif().get(274, 1) == 1
            and getattr(im, "n_frames", 1) == 1
        ) and im.width


def eligible(src):
    return bool(_eligible_width(src))


def staff(p):
    return {e["staffIndex"] for e in p["events"]}


def coherent(p, q):
    if (
        staff(p) != staff(q)
        or p["initialMeter"] != q["initialMeter"]
        or p["measureBeats"] != q["measureBeats"]
        or not set(q.get("timingReviewMeasures") or [])
        < set(p.get("timingReviewMeasures") or [])
    ):
        return False
    for i in staff(p):
        a, b = [
            Counter(e["midi"] for e in v["events"] if e["staffIndex"] == i)
            for v in (p, q)
        ]
        if 10 * sum((a & b).values()) < 9 * max(sum(a.values()), sum(b.values())):
            return False
    return True


class ScaleReader(PrintReader):
    def read(self, src, dst):
        src, dst = Path(src), Path(dst)
        doc = super().read(src, dst)
        self.scale = "original"
        width = _eligible_width(src)
        if not width or len(doc["pages"]) != 1:
            return doc
        p = doc["pages"][0]
        # Tone preparation never resizes. Reject native-scale retries before decoding.
        if not p.get("timingReviewMeasures") or len(staff(p)) < 3 or p["width"] <= width:
            return doc
        with tempfile.TemporaryDirectory() as d:
            path = prepare_path(src, Path(d) / "prepared.png")
            self.scale = "rejected"
            other = self.interpret_document(path, width=width)
            if len(other["pages"]) == 1 and coherent(p, other["pages"][0]):
                test = Path(d) / "test.musicxml"
                write_musicxml(other, test)
                dst.write_bytes(test.read_bytes())
                self.scale = "native"
                return other
        return doc
