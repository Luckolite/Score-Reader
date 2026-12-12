# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Verified tab fingerings for the standalone concert-pitch writer."""

import struct

from .musicxml_notation import element

_TUNING = "paired-tab-tuning"
_FRET = "paired-tab-fret"


def owns(event):
    qualifier = event.get("qualifierText")
    evidence = event.get("evidence", ())
    return (event.get("kind") == "UNRESOLVED_DIRECTION" and qualifier in (_TUNING, _FRET)
            and len(evidence) == 1 and evidence[0].get("sourceId") == qualifier)


def read_frets(score):
    notes = score.get("notes", ())
    marks = [mark for mark in score.get("expressiveEvents", ()) if owns(mark)]
    tunings = {mark.get("targetEventId") for mark in marks if mark["qualifierText"] == _TUNING}
    if len(tunings) != 1:
        return {}
    try:
        tuning = tuple(int(value) for value in next(iter(tunings)).split(","))
    except (ValueError, AttributeError):
        return {}
    if len(tuning) not in (6, 7) or any(not 21 <= pitch <= 88 for pitch in tuning):
        return {}
    result = {}
    for mark in marks:
        if mark["qualifierText"] != _FRET:
            continue
        try:
            owner = int(mark["eventId"].rsplit(":", 1)[1])
            position, step, string, fret = (int(value) for value in mark["targetEventId"].split(":"))
            measure = mark["start"]["measureIndex"]
            if not 0 <= owner < len(notes) or not 1 <= string <= len(tuning) or not 0 <= fret <= 36:
                continue
            note = notes[owner]
            bits, = struct.unpack(">i", struct.pack(">f", note["positionInMeasure"]))
        except (AttributeError, KeyError, TypeError, ValueError, struct.error):
            continue
        if (measure, step, position) == (note["measureIndex"], note["staffStep"], bits):
            result[owner] = (string, fret)
    return result


def write(note, fret):
    notation = note.find("notations")
    if notation is None:
        notation = element(note, "notations")
    technical = notation.find("technical")
    if technical is None:
        technical = element(notation, "technical")
    element(technical, "string", fret[0])
    element(technical, "fret", fret[1])
