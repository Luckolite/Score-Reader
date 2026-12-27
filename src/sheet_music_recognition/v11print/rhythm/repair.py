# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Local repeated-rest repair for compound-duple stacked chords.
Keep source identity anchors immutable. Only live array slots are compacted.
"""

from copy import deepcopy
import xml.etree.ElementTree as ET
from PIL import Image
import numpy as np

from .evidence import strokes, columns, members


def possible(xml):
    """Cheap prefilter for exported documents. No score titles or case IDs."""
    tree = ET.parse(xml)
    parts = tree.findall("part")
    if len(parts) != 2 or parts[0].find(".//pitch") is not None:
        return False
    signatures = {
        (x.findtext("beats"), x.findtext("beat-type")) for x in tree.findall(".//time")
    }
    if signatures != {("6", "8")}:
        return False
    bars = parts[1].findall("measure")
    return len(bars) >= 3 and all(len(m.findall("note/chord")) >= 6 for m in bars)


def safe_sources(p):
    s = p["score"]
    notes = s["notes"]
    c = s["clockContextSource"]
    b = s["beamSource"]
    if (
        set(p)
        - {
            "schemaVersion",
            "width",
            "height",
            "score",
            "events",
            "tablatureWarnings",
            "measureBeats",
            "totalBeats",
            "paperWhitening",
            "modelSha256",
            "initialMeter",
            "initialKeyFifths",
            "warnings",
            "sourcePage",
        }
        or p.get("tablatureWarnings")
        or set(s)
        - {
            "measures",
            "notes",
            "firstMeasureNumber",
            "keyChanges",
            "tempoChanges",
            "meterChanges",
            "rests",
            "techniqueChanges",
            "dynamicChanges",
            "playbackDirections",
            "expressiveEvents",
            "slurSource",
            "openingPickup",
            "tremoloSource",
            "multiRestGroups",
            "beamSource",
            "clockContextSource",
        }
    ):
        return False
    if (
        len(notes) != len(p["events"])
        or not notes
        or s["openingPickup"]
        or s.get("multiRestGroups")
        or s.get("playbackDirections")
        or s.get("expressiveEvents")
        or any(
            e["sourceNoteIndex"] != i
            or e["staffCount"] != 2
            or e["staffIndex"] != 1
            or e["measureIndex"] != notes[i]["measureIndex"]
            or notes[i]["staffCount"] != 2
            or notes[i]["staffIndex"] != 1
            or e.get("tiedFromPrevious")
            or e.get("kind", "PITCHED") != "PITCHED"
            for i, e in enumerate(p["events"])
        )
    ):
        return False
    if any(c[k] for k in ("printedValues", "voiceGroups", "restValues", "syncAnchors")):
        return False
    if (c["noteCount"], c["restCount"], c["measureCount"]) != (
        len(notes),
        len(s["rests"]),
        len(s["measures"]),
    ):
        return False
    for field in ("slurSource", "tremoloSource"):
        source = s[field]
        if source["noteOrigins"] != [None] * len(notes) or any(
            v for k, v in source.items() if k != "noteOrigins"
        ):
            return False
    if b["groups"] or len(b["noteOrigins"]) != len(notes):
        return False
    identities = [(o["pageIndex"], o["noteIndex"]) for o in b["noteOrigins"]]
    if len(set(identities)) != len(notes):
        return False
    if any(i != 0 for i, j in identities):
        return False
    attached = [
        (o["pageIndex"], o["noteIndex"])
        for col in b["detachedColumns"]
        for o in col["members"]
    ]
    if len(set(attached)) != len(attached) or not set(attached) <= set(identities):
        return False

    # Reject any additional owner-indexed fields unknown to this experiment.
    def known(x, path=()):
        if isinstance(x, list):
            return all(known(y, path) for y in x)
        if not isinstance(x, dict):
            return True
        for key, value in x.items():
            if key == "sourceNoteIndex" and path != ("events",):
                return False
            if key == "noteIndex" and path not in (
                ("score", "beamSource", "noteOrigins"),
                ("score", "beamSource", "detachedColumns", "members"),
            ):
                return False
            if key in {
                "noteIndices",
                "eventIndex",
                "eventIndices",
                "sourceEventIndex",
                "restIndex",
                "restIndices",
            }:
                return False
            if not known(value, path + (key,)):
                return False
        return True

    return known(p)


def _repair(doc, src):
    if len(doc["pages"]) != 1 or set(doc) - {
        "pages",
        "schemaVersion",
        "inputName",
        "initialBpm",
        "initialMeter",
        "initialKeyFifths",
    }:
        return
    p = doc["pages"][0]
    s = p["score"]
    beats = p["measureBeats"]
    if (
        len(beats) < 3
        or any(b != 3 for b in beats)
        or len(beats) != len(s["measures"])
        or s["meterChanges"] != [dict(measureIndex=0, numerator=6, denominator=8)]
        or p["totalBeats"] != sum(beats)
        or not safe_sources(p)
    ):
        return
    with Image.open(src) as im:
        if (
            im.width * im.height > 24000000
            or min(im.size) < 128
            or im.mode not in ("L", "RGB", "1")
            or im.getexif().get(274, 1) != 1
            or "transparency" in im.info
            or getattr(im, "n_frames", 1) != 1
            or abs(im.height * p["width"] / im.width - p["height"]) > 1.1
        ):
            return
        image = np.asarray(im.convert("L"))
    edits = []
    clean = 0
    remove = []
    sizes = set()
    for bar in range(len(beats)):
        obs = strokes(p, image, bar, 1)
        if not obs or not obs["certified"]:
            return
        anchors = obs["columns"]
        sizes.add(len(anchors[0]))
        # Require both voices to carry the same subdivision, never an unanchored cluster.
        for col in anchors:
            if not {1, -1} <= {s["notes"][i]["stemDirection"] for i in members(col)}:
                return
        allcols = columns(p, bar, 1)
        if len(allcols) == 3:
            drop = allcols[1][0]["sourceNoteIndex"]
            q = s["notes"][drop]
            if (
                allcols[1][0].get("boundaryTies")
                or q["boundaryTies"]
                or q["articulations"]
                or q["augmentationDots"]
                or q["followingRestBeats"]
                or q["writtenAccidental"] != 2
                or q["octaveShift"]
                or q.get("harmonicSemitones")
                or q.get("openStringTouch") is not None
            ):
                return
            if any(
                s["beamSource"]["noteOrigins"][drop] in col["members"]
                for col in s["beamSource"]["detachedColumns"]
            ):
                return
            remove.append(drop)
        updates = []
        for ordinal, col in enumerate(anchors):
            target = 3 * bar + ordinal * 1.5
            for e in col:
                i = e["sourceNoteIndex"]
                if e["startBeat"] != target or e["durationBeats"] != 0.5:
                    updates.append((i, target))
        if not updates and len(allcols) == 2:
            clean += 1
        edits.extend(updates)
    if len(sizes) != 1 or clean < 2 or not edits or len(remove) > 1:
        return
    out = deepcopy(doc)
    page = out["pages"][0]
    score = page["score"]
    for i, target in edits:
        page["events"][i].update(
            startBeat=target, durationBeats=0.5, durationFallback=False
        )
        score["notes"][i]["beamCount"] = 1
    for i in reversed(remove):
        del page["events"][i]
        del score["notes"][i]
        for field in ("beamSource", "slurSource", "tremoloSource"):
            del score[field]["noteOrigins"][i]
        score["clockContextSource"]["noteCount"] -= 1
    for i, e in enumerate(page["events"]):
        e["sourceNoteIndex"] = i
    if not safe_sources(page):
        return
    return out


def repair(doc, src):
    try:
        return _repair(doc, src)
    except (ValueError, KeyError, IndexError, TypeError, ZeroDivisionError, OSError):
        return None
