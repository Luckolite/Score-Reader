# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Single-checkpoint reader with conservative lower-clef verification."""

from pathlib import Path
import tempfile
import copy
import xml.etree.ElementTree as ET

from .reader8 import ScaleReader, write_musicxml, Image
from sheet_music_recognition.clef_continuity import _pitch
from .bass import verified, np


def proposed(src, xml):
    if src.suffix.lower() not in (".png", ".jpg", ".jpeg"):
        return
    root = ET.parse(xml)
    if [c.text for c in root.findall(".//clef/sign")] != ["G", "G"]:
        return
    keys = {int(f.text) for f in root.findall(".//key/fifths")}
    if len(keys) != 1 or not 2 <= min(keys) <= 7:
        return
    key = keys.pop()
    with Image.open(src) as im:
        if (
            im.width > 4096
            or im.height > im.width * 0.55
            or im.getexif().get(274, 1) != 1
            or getattr(im, "n_frames", 1) != 1
            or "transparency" in im.info
            or im.mode not in ("RGB", "L", "1")
        ):
            return
        if verified(np.asarray(im.convert("L")), key):
            return key


def revise(doc, key):
    if not key or len(doc["pages"]) != 1:
        return
    p = doc["pages"][0]
    if p.get("printedGrandStaff") != dict(
        upperStaffIndex=0, lowerStaffIndex=1, staffCount=2
    ):
        return
    notes = p["score"]["notes"]
    events = p["events"]
    if len(notes) != len(events) or p["score"]["keyChanges"] != [
        dict(measureIndex=0, fifths=key)
    ]:
        return
    updates = {}
    for i, (m, e) in enumerate(zip(notes, events)):
        if (
            e.get("sourceNoteIndex") != i
            or e.get("clefInferred")
            or m.get("clefBottomDiatonic") != 30
            or e.get("clefBottomDiatonic", 30) != 30
            or m["staffCount"] != 2
            or any(m[k] != e[k] for k in ("staffIndex", "staffCount", "measureIndex"))
        ):
            return
        if m["staffIndex"] != 1:
            continue
        if (
            any(
                m.get(k) for k in ("crossStaffBeam", "harmonicSemitones", "octaveShift")
            )
            or e.get("writtenMidi") is not None
            or e.get("boundaryPitch", 30 + m["staffStep"]) != 30 + m["staffStep"]
            or e.get("midi") != _pitch(m, 30, key)
        ):
            return
        new = _pitch(m, 18, key)
        if not 0 <= new <= 127:
            return
        updates[i] = new
    if not updates:
        return
    result = copy.deepcopy(doc)
    page = result["pages"][0]
    for i, midi in updates.items():
        page["score"]["notes"][i]["clefBottomDiatonic"] = 18
        event = page["events"][i]
        event["midi"] = midi
        if "boundaryPitch" in event:
            event["boundaryPitch"] = 18 + page["score"]["notes"][i]["staffStep"]
        if "clefBottomDiatonic" in event:
            event["clefBottomDiatonic"] = 18
    return result


class ClefReader(ScaleReader):
    def read(self, src, dst):
        doc = super().read(src, dst)
        self.changed = False
        alt = revise(doc, proposed(Path(src), Path(dst)))
        if alt is None:
            return doc
        with tempfile.TemporaryDirectory() as folder:
            tmp = Path(folder) / "corrected.musicxml"
            write_musicxml(alt, tmp)
            Path(dst).write_bytes(tmp.read_bytes())
        self.changed = True
        return alt


from .pulse import retry


class RhythmReader(ClefReader):
    def read(self, src, dst):
        doc = super().read(src, dst)
        self.raw = False
        with tempfile.TemporaryDirectory() as folder:
            alt = retry(self, Path(src), doc, Path(dst), Path(folder), write_musicxml)
            if alt is not None:
                self.raw = True
                return alt
        return doc
