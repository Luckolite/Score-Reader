# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Detect an overfull dotted run and verify it against the original grayscale."""

import xml.etree.ElementTree as ET
from collections import Counter
from .tone import prepare_path


def conflicts(path):
    result = set()
    for part in ET.parse(path).findall("part"):
        for i, m in enumerate(part.findall("measure")):
            attacks = [
                u
                for u in m.findall("note")
                if u.find("pitch") is not None and u.find("chord") is None
            ]
            for lane in {u.findtext("staff") for u in attacks}:
                seq = [u for u in attacks if u.findtext("staff") == lane]
                if (
                    len(seq) >= 6
                    and len(seq) % 2 == 0
                    and all(
                        u.findtext("type") == "eighth"
                        and u.find("time-modification") is None
                        for u in seq
                    )
                    and sum(u.find("dot") is not None for u in seq) == 1
                ):
                    result.add((part.get("id"), i, lane, len(seq)))
    return result


def retry(reader, src, doc, xml, folder, write):
    cases = conflicts(xml)
    if not cases or len(doc["pages"]) != 1:
        return
    p = doc["pages"][0]
    if not p.get("printedGrandStaff") or not p.get("timingReviewMeasures"):
        return
    if not any(
        i in p["timingReviewMeasures"]
        and i < len(p["measureBeats"])
        and p["measureBeats"][i] * 2 == n
        for _, i, _, n in cases
    ):
        return
    if prepare_path(src, folder / "normalized.png") == src:
        return
    reader.paper_whitening.uncertain_context = False
    alt = reader.interpret_document(src, width=p["width"])
    if len(alt["pages"]) != 1:
        return
    q = alt["pages"][0]
    if q.get("timingReviewMeasures") or any(
        q.get(k) != p.get(k)
        for k in ("printedGrandStaff", "measureBeats", "initialMeter")
    ):
        return
    for i in (0, 1):
        a, b = [
            Counter(
                (e["measureIndex"], e["midi"])
                for e in page["events"]
                if e["staffIndex"] == i
            )
            for page in (p, q)
        ]
        if not a or 2 * sum((a & b).values()) < 0.8 * (
            sum(a.values()) + sum(b.values())
        ):
            return
    out = folder / "raw.musicxml"
    write(alt, out)
    if conflicts(out) < cases:
        xml.write_bytes(out.read_bytes())
        return alt
