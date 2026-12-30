# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Conservative paired-eighth overlap repair. Source observations remain immutable."""

from copy import deepcopy
from hashlib import sha256
from io import BytesIO
from pathlib import Path
import xml.etree.ElementTree as ET

import numpy as np
from PIL import Image


def possible(xml):
    tree = xml if isinstance(xml, ET.ElementTree) else ET.parse(xml)
    if len(tree.findall("part")) != 1 or {
        (t.findtext("beats"), t.findtext("beat-type")) for t in tree.findall(".//time")
    } != {("4", "4")}:
        return False
    for bar in tree.findall("part/measure"):
        upper = [n for n in bar.findall("note") if n.findtext("staff") == "1"]
        attacks = [
            n for n in upper if n.find("pitch") is not None and n.find("chord") is None
        ]
        dotted = [n for n in attacks if n.find("dot") is not None]
        if (
            len(attacks) == 8
            and len(dotted) == 1
            and dotted[0].findtext("beam") == "end"
            and all(n.findtext("type") == "eighth" for n in attacks)
            and len({n.findtext("voice") for n in attacks}) == 2
            and any(
                n.find("rest") is not None and n.findtext("type") == "16th"
                for n in upper
            )
        ):
            return True
    return False


def origin(o):
    return o["pageIndex"], o["noteIndex"]


def paired(beams, cols):
    origins = list(map(origin, beams["noteOrigins"]))
    if len(set(origins)) != len(origins):
        return False
    sets = [frozenset(origins[e["sourceNoteIndex"]] for e in col) for col in cols]
    targets = set().union(*sets)
    expected = set(zip(sets[::2], sets[1::2]))
    if any(
        origin(o) in targets for c in beams["detachedColumns"] for o in c["members"]
    ):
        return False
    for g in beams["groups"]:
        groups = tuple(frozenset(map(origin, c["members"])) for c in g["columns"])
        if not any(x & targets for x in groups):
            continue
        if (
            groups not in expected
            or g["bridges"] != [1]
            or g["hooks"]
            or any(len(x) != len(c["members"]) for x, c in zip(groups, g["columns"]))
        ):
            return False
        expected.remove(groups)
    return not expected


def image_ok(src, p, points, space):
    data = Path(src).read_bytes()
    ref = p["score"]["clockContextSource"]["origin"]
    size = (p["width"], p["height"])
    if sha256(data).hexdigest() != ref["documentSha256"] or size != (
        ref["width"],
        ref["height"],
    ):
        return False
    with Image.open(BytesIO(data)) as img:
        if abs(img.width / img.height / (size[0] / size[1]) - 1) > 0.005:
            return False
        gray = np.asarray(img.convert("L").resize(size, Image.Resampling.BOX))
    for e in points:
        # Both ledger-line heads must be dark, with a clean dot space above-right.
        x, y = e["x"], e["y"]

        def patch(a, b, c, d):
            return gray[
                round(y + c * space) : round(y + d * space),
                round(x + a * space) : round(x + b * space),
            ]

        if not (2 * space < x < size[0] - 2 * space and space < y < size[1] - space):
            return False
        side = patch(0.78, 1.56, -0.95, -0.18)
        head = patch(-0.36, 0.36, -0.27, 0.27)
        bg = float(np.median(side))
        if side.min() < 0.85 * bg or np.mean(head < 0.72 * bg) < 0.75:
            return False
    return True


def candidate(p, m):
    s = p["score"]
    ns = s["notes"]
    if any(r["measureIndex"] == m for r in s["rests"]):
        return
    events = [e for e in p["events"] if e["measureIndex"] == m]
    upper = [e for e in events if e["staffIndex"] == 0]
    lower = [e for e in events if e["staffIndex"] == 1]
    base = sum(p["measureBeats"][:m])
    cols = {}

    def note(e):
        return ns[e["sourceNoteIndex"]]

    for e in events:
        n = note(e)
        w = e["writtenPlacement"]
        if (
            e["staffIndex"] != n["staffIndex"]
            or n["measureIndex"] != m
            or e["staffCount"] != 2
            or n["staffCount"] != 2
            or e["durationFallback"]
            or e["tiedFromPrevious"]
            or n["crossStaffBeam"]
            or n["tiedFromPrevious"]
            or n["boundaryTies"]
            or n["tupletDivisor"] != 1
            or n["tupletNormalNotes"] != 1
            or n["visualSize"] != "FULL"
            or n["followingRestBeats"]
            or n["leadingRestBeats"]
            or w["principalIndex"] != -1
            or w["ordinal"] != -1
            or w["durationBeats"] != e["durationBeats"]
            or w["onsetBeats"] != e["startBeat"] - base
        ):
            return
    for e in upper:
        n = note(e)
        if (
            n["beamCount"] != 1
            or n["stemDirection"] != 1
            or n["augmentationDots"] not in (0, 1)
            or e["durationBeats"] != 0.5 + 0.25 * n["augmentationDots"]
        ):
            return
        cols.setdefault(e["startBeat"] - base, []).append(e)
    if len(cols) != 8:
        return
    keys = sorted(cols)
    seq = [cols[k] for k in keys]
    shifted = [i for i, k in enumerate(keys) if k != i * 0.5]
    dotted = [i for i, c in enumerate(seq) for e in c if note(e)["augmentationDots"]]
    if len(shifted) != 1 or len(dotted) != 1:
        return
    a, b = dotted[0], shifted[0]
    if not (
        a < b < 7
        and a % 2
        and b % 2
        and keys[b] == 0.5 * b + 0.25
        and paired(s["beamSource"], seq)
    ):
        return
    points = [seq[i][0] for i in (a, b)]
    if any(len(seq[i]) != 1 or note(seq[i][0])["staffStep"] != -2 for i in (a, b)):
        return
    # Independent spacing from simultaneous heads, excluding ledger-line distortions.
    scales = [
        2 * abs(u["y"] - v["y"]) / abs(note(u)["staffStep"] - note(v)["staffStep"])
        for c in seq
        for u, v in zip(c, c[1:])
        if note(u)["staffStep"] != note(v)["staffStep"]
    ]
    if len(scales) < 2:
        return
    sp = float(np.median(scales))
    if not (
        8 <= sp <= 60
        and min(scales) > 0.85 * sp
        and max(scales) < 1.15 * sp
        and abs(points[0]["y"] - points[1]["y"]) < 0.3 * sp
    ):
        return
    xs = [float(np.mean([e["x"] for e in c])) for c in seq]
    dx = np.diff(xs)
    if not (
        1.3 * sp < min(dx)
        and max(dx) < 1.75 * min(dx)
        and all(abs(e["x"] - x) < 0.25 * sp for x, c in zip(xs, seq) for e in c)
    ):
        return
    for i in (a, b):
        if abs(xs[i] - (xs[i - 1] + xs[i + 1]) / 2) > 0.32 * sp:
            return
    # Require a separate, complete lower timeline corroborating all downbeats.
    times = {}
    for e in lower:
        k = e["startBeat"] - base
        if (
            k not in (0, 0.5, 1, 1.5, 2, 2.5, 3, 3.5)
            or abs(e["x"] - xs[int(2 * k)]) > 0.45 * sp
            or times.setdefault(k, e["durationBeats"]) != e["durationBeats"]
        ):
            return
    if not {0, 1, 2, 3} <= times.keys() or any(
        times[k] != end - k for k, end in zip(sorted(times), sorted(times)[1:] + [4])
    ):
        return
    return points, sp, 0.5 * b


def repair(doc, src):
    try:
        (p,) = doc["pages"]
        s = p["score"]
        cc = s["clockContextSource"]
        ns = s["notes"]
        if (
            p["initialMeter"] != [4, 4]
            or p["printedGrandStaff"]
            != {"upperStaffIndex": 0, "lowerStaffIndex": 1, "staffCount": 2}
            or s["meterChanges"]
            or s["openingPickup"]
            or set(p["measureBeats"]) != {4}
            or cc["voiceGroups"]
            or cc["syncAnchors"]
            or s["tremoloSource"]["pairs"]
            or len(ns) != len(p["events"])
            or len(ns) != len(s["beamSource"]["noteOrigins"])
            or any(
                e["sourceNoteIndex"] != i or e["measureIndex"] != ns[i]["measureIndex"]
                for i, e in enumerate(p["events"])
            )
        ):
            return
        bars = {
            n["measureIndex"]
            for n in ns
            if n["staffIndex"] == 0 and n["augmentationDots"] and n["beamCount"] == 1
        }
        (result,) = [r for m in bars if (r := candidate(p, m))]
        points, sp, onset = result
        if not image_ok(src, p, points, sp):
            return
        out = deepcopy(doc)
        page = out["pages"][0]
        i, j = [e["sourceNoteIndex"] for e in points]
        page["score"]["notes"][i]["augmentationDots"] = 0
        dot, late = page["events"][i], page["events"][j]
        dot["durationBeats"] = dot["writtenPlacement"]["durationBeats"] = 0.5
        late["startBeat"] -= 0.25
        late["writtenPlacement"]["onsetBeats"] = onset
        return out
    except (
        OSError,
        ValueError,
        KeyError,
        IndexError,
        TypeError,
        OverflowError,
        ZeroDivisionError,
    ):
        return None
