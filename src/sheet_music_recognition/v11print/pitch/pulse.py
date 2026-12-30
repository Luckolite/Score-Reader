# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Restore missing aligned chord heads only when two independent reads agree
on all retained attacks, and cross-staff notation and rest glyphs close the bars.
"""

from copy import deepcopy
import xml.etree.ElementTree as ET
from hashlib import sha256
from pathlib import Path

from .common import clean, columns, cv2, errors, grouped, heads, mask, np, page


def possible(xml):
    tree = xml if isinstance(xml, ET.ElementTree) else ET.parse(xml)
    if len(tree.findall("part")) != 1 or {
        (t.findtext("beats"), t.findtext("beat-type")) for t in tree.findall(".//time")
    } != {("4", "4")}:
        return False
    for m in tree.findall("part/measure"):
        if len(m.findall("note/chord")) < 6:
            continue
        rows = [
            [n for n in m.findall("note") if n.findtext("staff") == staff]
            for staff in ("1", "2")
        ]
        if (
            all(
                [n.findtext("type") for n in row if n.find("rest") is not None]
                == ["eighth", "quarter"]
                and [
                    n.findtext("type")
                    for n in row
                    if n.find("pitch") is not None and n.find("chord") is None
                ]
                == ["quarter", "quarter"]
                for row in rows
            )
            and not rows[0][1].findall("chord")
            and rows[1][1].findall("chord")
        ):
            return True
    return False


def mapping(p):
    d = {
        (e["staffIndex"], e["startBeat"], e["midi"], e["durationBeats"]): e
        for e in p["events"]
    }
    if len(d) != len(p["events"]):
        raise ValueError("multiple voices")
    return d


def sample(ink, p, r):
    m = p["score"]["measures"][r["measureIndex"]]
    x = round(
        p["width"] * (m["left"] + (m["right"] - m["left"]) * r["positionInMeasure"])
    )
    y = round(r["pageY"] * p["height"])
    patch = ink[y - 35 : y + 35, x - 18 : x + 18]
    if patch.shape != (70, 36) or not 0.045 < patch.mean() < 0.35:
        raise ValueError("ambiguous rest crop")
    return patch


def corr(a, b):
    return float(cv2.matchTemplate(b, a[8:-8, 6:-6], cv2.TM_CCORR_NORMED).max())


def layout(p, m):
    s = p["score"]
    notes = s["notes"]
    rows = []
    for staff in (0, 1):
        cols = columns(p, m, staff)
        rests = sorted(
            [
                r
                for r in s["rests"]
                if r["measureIndex"] == m and r["staffIndex"] == staff
            ],
            key=lambda r: r["positionInMeasure"],
        )
        if len(rests) != 2 or any(
            r["kind"] != "LITERAL" or r["durationBeats"] != 0.5 for r in rests
        ):
            raise ValueError("other rest pattern")
        for c in cols:
            a = [notes[i] for i in c]
            if (
                len(c) < 3
                or any(
                    not clean(n) or n["augmentationDots"] or n["octaveShift"] for n in a
                )
                or len({n["staffStep"] for n in a}) != len(c)
                or np.ptp([n["positionInMeasure"] for n in a]) > 0.025
            ):
                raise ValueError("ambiguous chord")
        rows.append((cols, rests))
    return rows


def centers(p, cols):
    ns = p["score"]["notes"]
    return [np.mean([ns[i]["positionInMeasure"] for i in c]) for c in cols]


def regular(p, m, ink, extra):
    ns = p["score"]["notes"]
    ev = p["events"]
    refs = []
    axes = []
    for staff, (cols, rests) in enumerate(layout(p, m)):
        if (
            len(cols) != 2
            or len(cols[0]) != len(cols[1])
            or grouped(p["score"], cols[0] + cols[1])
        ):
            return
        if not staff and set(cols[0]) - extra != {
            i for i in cols[0] if ns[i]["stemDirection"] == 1
        }:
            return
        a, b = centers(p, cols)
        axis = [a, rests[0]["positionInMeasure"], b, rests[1]["positionInMeasure"]]
        dx = np.diff(axis)
        if not (
            0 < a < 0.16
            and 0.15 < min(dx)
            and max(dx) < 1.3 * min(dx)
            and 0.65 < axis[-1] < 0.85
        ):
            return
        axes.append(axis)
        for j, c in enumerate(cols):
            for i in c:
                n = ns[i]
                if (
                    n["tiedFromPrevious"]
                    or n["followingRestBeats"] != 0.5
                    or ev[i]["startBeat"] != 4 * m + 1.5 * j
                    or (
                        n["beamCount"],
                        n["unbeamedDurationBeats"],
                        ev[i]["durationBeats"],
                    )
                    not in ([(1, 0, 0.5), (0, 1, 1)] if i in extra else [(0, 1, 1)])
                ):
                    return
        refs.extend(sample(ink, p, r) for r in rests)
    if (
        np.max(np.abs(np.subtract(*axes))) > 0.025
        or min(corr(a, b) for a in refs for b in refs) < 0.70
    ):
        return
    return refs


def syncopation(p, m, ink, refs):
    # Independent adjacent-bar check. A clipped final quarter and two rests
    # give a unique closure if one rest is a quarter and one an eighth.
    ns = p["score"]["notes"]
    ev = p["events"]
    rows = layout(p, m)
    short = []
    axes = []
    for cols, rests in rows:
        if len(cols) != 3:
            return
        a, b, c = centers(p, cols)
        axis = [a, rests[0]["positionInMeasure"], rests[1]["positionInMeasure"], b, c]
        dx = np.diff(axis)
        if not (
            0 < a < 0.16
            and min(dx) > 0.07
            and min(dx[:2]) > 1.35 * max(dx[2:])
            and max(dx[2:]) < 1.3 * min(dx[2:])
        ):
            return
        axes.append(axis)
        if {ns[i]["staffStep"] for i in cols[1]} != {
            ns[i]["staffStep"] for i in cols[2]
        }:
            return
        for j, col in enumerate(cols):
            for i in col:
                n = ns[i]
                if (
                    n["tiedFromPrevious"] != (j == 2)
                    or n["beamCount"] != int(j == 1)
                    or n["unbeamedDurationBeats"] != int(j != 1)
                    or n["followingRestBeats"] != int(j == 0)
                    or ev[i]["durationBeats"] != (1 if j == 0 else 0.5)
                    or ev[i]["startBeat"] != 4 * m + [0, 2, 2.5][j]
                ):
                    return
        long = sample(ink, p, rests[0])
        short.append(sample(ink, p, rests[1]))
        if (
            min(corr(long, x) for x in refs) < 0.7
            or max(corr(short[-1], x) for x in refs) > 0.68
        ):
            return
    if corr(*short) < 0.69 or np.max(np.abs(np.subtract(*axes))) > 0.025:
        return
    return rows


def accepts(normal, raw, src):
    try:
        a, p = page(normal), page(raw)
        s = p["score"]
        if (
            a["measureBeats"] != p["measureBeats"]
            or set(p["measureBeats"]) != {4}
            or p["initialMeter"] != [4, 4]
            or s["meterChanges"]
            or s["beamSource"]["groups"]
            or a["width"] != p["width"]
            or a["height"] != p["height"]
            or p["width"] != 2048
        ):
            return
        A, B = mapping(a), mapping(p)
        if not A.keys() < B.keys() or len(B) - len(A) < 2:
            return
        for k, e in A.items():
            if (
                abs(e["x"] - B[k]["x"]) > 3
                or abs(e["y"] - B[k]["y"]) > 3
                or e["tiedFromPrevious"] != B[k]["tiedFromPrevious"]
            ):
                return
        additions = [v for k, v in B.items() if k not in A]
        (m,) = {e["measureIndex"] for e in additions}
        if any(e["staffIndex"] != 0 or e["startBeat"] != 4 * m for e in additions):
            return
        data = Path(src).read_bytes()
        if (
            sha256(data).hexdigest()
            != s["clockContextSource"]["origin"]["documentSha256"]
        ):
            return
        ink = mask(data, p)
        if not heads(ink, additions):
            return
        clean_ink = cv2.subtract(
            ink, cv2.morphologyEx(ink, cv2.MORPH_OPEN, np.ones((1, 29), np.uint8))
        )
        refs = regular(p, m, clean_ink, {e["sourceNoteIndex"] for e in additions})
        if not refs:
            return
        out = deepcopy(raw)
        q = out["pages"][0]
        notes = q["score"]["notes"]
        ev = q["events"]
        for cols, rests in layout(q, m):
            for r in rests:
                r["durationBeats"] = 1.0
            for j, col in enumerate(cols):
                for i in col:
                    notes[i].update(
                        beamCount=0, unbeamedDurationBeats=1.0, followingRestBeats=1.0
                    )
                    ev[i].update(startBeat=4.0 * m + 2 * j, durationBeats=1.0)
        if m:
            try:
                rows = syncopation(q, m - 1, clean_ink, refs)
            except ValueError:
                rows = None
            if rows:
                for cols, rests in rows:
                    rests[0]["durationBeats"] = 1.0
                    for i in cols[0]:
                        notes[i]["followingRestBeats"] = 1.5
                    for i in cols[1] + cols[2]:
                        ev[i]["startBeat"] += 0.5
                    for i in cols[2]:
                        ev[i]["durationBeats"] = 1.0
        return out
    except errors:
        return None
