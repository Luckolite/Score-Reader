# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Review ambiguous clocks only with corroborating printed note values."""

import xml.etree.ElementTree as ET
from collections import Counter


def possible(xml):
    root = xml if isinstance(xml, ET.ElementTree) else ET.parse(xml)
    if len(root.findall("part")) != 1 or len(root.findall(".//clef/sign")) != 2:
        return False
    bars = root.findall("part/measure")
    dots = [
        n
        for n in root.findall(".//note")
        if n.find("dot") is not None and n.find("pitch") is not None
    ]
    kinds = {n.findtext("type") for n in root.findall(".//note/rest/..")}
    return (
        len(bars) >= 4
        and len(dots) >= max(6, len(root.findall(".//note/pitch")) / 3)
        and any(n.findtext("type") == "half" for n in dots)
    ) or (
        len(bars) >= 3
        and len(kinds) >= 2
        and sum(len(m.findall("note/rest")) >= 2 for m in bars) >= 3
        and sum(n.findtext("type") == "16th" for n in root.findall(".//note/rest/.."))
        >= 4
    )


def overlap(p):
    ends = []
    total = 0
    for beats in p["measureBeats"]:
        total += beats
        ends.append(total)
    return sum(
        e["startBeat"] + e["durationBeats"] > ends[e["measureIndex"]] + 1e-5
        for e in p["events"]
    )


def common(p):
    return (
        p.get("printedGrandStaff")
        and not p["score"].get("openingPickup")
        and len(p["measureBeats"]) >= 3
        and not any(e.get("writtenPlacement") for e in p["events"])
    )


def compound(p):
    s = p["score"]
    if (
        not common(p)
        or s["meterChanges"]
        or s["clockContextSource"]["meters"]
        or p["initialMeter"] != [4, 4]
        or set(p["measureBeats"]) != {4.0}
        or len(p["measureBeats"]) < 4
        or overlap(p) < 3
    ):
        return False
    # A simple triple bar has the same length. Require an independent
    # two-pulse subdivision before preferring compound duple.
    full = set()
    half = set()
    grids = 0
    for j in range(len(p["measureBeats"])):
        for staff in range(2):
            hits = [
                e
                for e in p["events"]
                if e["staffIndex"] == staff and e["measureIndex"] == j
            ]
            long = {e["startBeat"] - 4 * j for e in hits if e["durationBeats"] == 3}
            short = {e["startBeat"] - 4 * j for e in hits if e["durationBeats"] == 1.5}
            if 0 in long:
                full.add(j)
            if {0, 1.5} <= short:
                half.add(j)
            if {e["startBeat"] - 4 * j for e in hits if e["durationBeats"] == 0.5} == {
                0,
                0.5,
                1,
                1.5,
                2,
                2.5,
            }:
                grids += 1
    return len(full) * 2 >= len(p["measureBeats"]) and len(half) >= 2 and grids >= 1


def signature(p, j, staff):
    rests = tuple(
        r["durationBeats"]
        for r in sorted(p["score"]["rests"], key=lambda r: r["positionInMeasure"])
        if r["staffIndex"] == staff
        and r["measureIndex"] == j
        and r["kind"] == "LITERAL"
    )
    offset = sum(p["measureBeats"][:j])
    rhythm = tuple(
        sorted(
            (e["startBeat"] - offset, e["durationBeats"])
            for e in p["events"]
            if e["staffIndex"] == staff and e["measureIndex"] == j
        )
    )
    return rests, rhythm


def motif(p):
    if not common(p) or not overlap(p) or len(p.get("timingReviewMeasures") or []) != 1:
        return
    j = p["timingReviewMeasures"][0]
    for staff in range(2):
        a, b = signature(p, j, staff)
        if not a or len(b) < 2:
            continue
        others = Counter(
            signature(p, k, staff)
            for k, d in enumerate(p["measureBeats"])
            if k != j and d == p["measureBeats"][j]
        )
        for (rests, rhythm), count in others.items():
            if (
                count >= 2
                and len(rests) == len(a)
                and sum(x != y for x, y in zip(rests, a)) == 1
                and sum(a) > sum(rests)
                and sorted(d for _, d in rhythm) == sorted(d for _, d in b)
            ):
                return j, staff, (rests, rhythm)


def identity(p):
    return Counter((e["measureIndex"], e["staffIndex"], e["midi"]) for e in p["events"])


def accept(p, q, mode):
    if (
        not common(q)
        or q.get("timingReviewMeasures")
        or identity(p) != identity(q)
        or p["score"]["keyChanges"] != q["score"]["keyChanges"]
        or overlap(q) >= overlap(p)
    ):
        return False
    if mode == "compound":
        return (
            compound(p)
            and q["initialMeter"] == [6, 8]
            and q["measureBeats"] == [3] * len(p["measureBeats"])
            and 3 * overlap(q) < overlap(p)
        )
    match = motif(p)
    if (
        not match
        or p["measureBeats"] != q["measureBeats"]
        or p["initialMeter"] != q["initialMeter"]
    ):
        return False
    j, staff, sig = match

    def untouched(x):
        return Counter(
            (
                e["measureIndex"],
                e["staffIndex"],
                e["midi"],
                e["startBeat"],
                e["durationBeats"],
            )
            for e in x["events"]
            if (e["measureIndex"], e["staffIndex"]) != (j, staff)
        )

    return (
        signature(q, j, staff) == sig
        and untouched(p) == untouched(q)
        and overlap(q) == 0
    )
