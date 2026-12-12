# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""MusicXML harmonies from previously verified printed chord evidence."""

import re
from .musicxml_notation import element

_CHORD = re.compile(
    r"([A-G])([#b♯♭]?)(maj7|M7|m7|dim7|m7b5|sus2|sus4|add9|maj|min|dim|aug|sus|m|7|6|9|11|13)?"
    r"(?:/([A-G])([#b♯♭]?))?"
)
_KINDS = {
    "": "major", "maj": "major", "m": "minor", "min": "minor",
    "dim": "diminished", "aug": "augmented", "7": "dominant",
    "maj7": "major-seventh", "M7": "major-seventh", "m7": "minor-seventh",
    "dim7": "diminished-seventh", "m7b5": "half-diminished",
    "sus": "suspended-fourth", "sus2": "suspended-second",
    "sus4": "suspended-fourth", "6": "major-sixth", "9": "dominant-ninth",
    "11": "dominant-11th", "13": "dominant-13th", "add9": "major",
}


def owns(mark):
    return mark.get("kind") == "UNRESOLVED_DIRECTION" and mark.get("qualifierText") == "printed-chord-symbol"


def write_harmony(measure, mark, offset):
    if not owns(mark):
        return False
    evidence = mark.get("evidence", ())
    if len(evidence) != 1:
        return False
    match = _CHORD.fullmatch(evidence[0].get("printedText", "").strip())
    if match is None:
        return False
    root, root_alter, quality, bass, bass_alter = match.groups()
    quality = quality or ""
    harmony = element(measure, "harmony")
    _pitch(harmony, "root", root, root_alter)
    element(harmony, "kind", _KINDS[quality], text=quality)
    if bass:
        _pitch(harmony, "bass", bass, bass_alter)
    if quality == "add9":
        degree = element(harmony, "degree")
        element(degree, "degree-value", 9)
        element(degree, "degree-alter", 0)
        element(degree, "degree-type", "add")
    if offset:
        element(harmony, "offset", offset)
    return True


def _pitch(parent, tag, step, alteration):
    pitch = element(parent, tag)
    element(pitch, tag + "-step", step)
    if alteration:
        element(pitch, tag + "-alter", 1 if alteration in ("#", "♯") else -1)
