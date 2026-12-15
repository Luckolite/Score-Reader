# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Verified tab fingerings for the standalone concert-pitch writer."""

from copy import deepcopy
import struct
import xml.etree.ElementTree as ET

from .musicxml_notation import element

_TUNING = "paired-tab-tuning"
_FRET = "paired-tab-fret"


def owns(event):
    qualifier = event.get("qualifierText")
    evidence = event.get("evidence", ())
    return (event.get("kind") == "UNRESOLVED_DIRECTION" and qualifier in (_TUNING, _FRET)
            and len(evidence) == 1 and evidence[0].get("sourceId") == qualifier)


def read(page):
    score = page['score']
    events = page['events']
    notes = score.get("notes", ())
    marks = [mark for mark in score.get("expressiveEvents", ()) if owns(mark)]
    tunings = {mark.get("targetEventId") for mark in marks if mark["qualifierText"] == _TUNING}
    if len(tunings) != 1:
        return None, {}
    try:
        tuning = tuple(int(value) for value in next(iter(tunings)).split(","))
    except (ValueError, AttributeError):
        return None, {}
    if len(tuning) not in (6, 7) or any(not 21 <= pitch <= 88 for pitch in tuning):
        return None, {}
    if len(notes) != len(events):
        return tuning, {}
    claims = {}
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
        event = events[owner]
        if (type(event.get('sourceNoteIndex')) is not int or event['sourceNoteIndex'] != owner
                or (measure, step, position) != (note.get('measureIndex'), note.get('staffStep'), bits)
                or event.get('measureIndex') != measure
                or any(row.get('staffIndex') != 0 or row.get('staffCount') != 1
                       for row in (mark, event, note))
                or event.get('kind', 'PITCHED') != 'PITCHED' or note.get('kind', 'PITCHED') != 'PITCHED'):
            continue
        claims.setdefault(owner, set()).add((string, fret))
    result = {}
    for owner, choices in claims.items():
        if len(choices) == 1:
            string, fret = next(iter(choices))
            if tuning[string-1] + fret == events[owner].get('midi'):
                result[owner] = (string, fret)
    return tuning, result


def write(note, fret):
    notation = note.find("notations")
    if notation is None:
        notation = element(note, "notations")
    technical = notation.find("technical")
    if technical is None:
        technical = element(notation, "technical")
    element(technical, "string", fret[0])
    element(technical, "fret", fret[1])


def _tuning(attributes, pitches):
    clef = element(attributes, 'clef')
    element(clef, 'sign', 'TAB')
    element(clef, 'line', 5)
    details = element(attributes, 'staff-details')
    element(details, 'staff-type', 'alternate')
    element(details, 'staff-lines', len(pitches))
    # Decoder string 1 is on top. MusicXML tuning line 1 is on the bottom.
    for line, midi in enumerate(reversed(pitches), 1):
        row = element(details, 'staff-tuning', line=line)
        octave, pitch = divmod(midi, 12)
        element(row, 'tuning-step', 'CCDDEFFGGAAB'[pitch])
        if pitch in (1, 3, 6, 8, 10):
            element(row, 'tuning-alter', 1)
        element(row, 'tuning-octave', octave-1)


def _visible_links(standard):
    # Numbers may be reused after a pair closes, and voice order can place a
    # stop before its start. Keep both ends only on one verified string.
    pending, visible = {}, set()
    for note in standard.iter('note'):
        string = (note.findtext('notations/technical[fret]/string')
                  if note.get('print-object') != 'no' else None)
        for mark in note.iter():
            if mark.tag not in ('slide', 'hammer-on', 'pull-off'):
                continue
            key = mark.tag, mark.get('number')
            if key in pending:
                other, other_string = pending.pop(key)
                if string and string == other_string:
                    visible.update((other, mark))
            else:
                pending[key] = mark, string
    return visible


def _tab_note(source, links):
    # Cues keep the voice clock without adding a second sounding attack.
    note = ET.Element('note')
    grace = source.find('grace')
    if grace is not None:
        marker = element(note, 'grace')
        if grace.get('slash'):
            marker.set('slash', grace.get('slash'))
    if source.find('pitch') is not None:
        element(note, 'cue')
    for child in source:
        if child.tag in ('chord', 'pitch', 'rest', 'duration', 'voice', 'type', 'dot', 'time-modification'):
            note.append(deepcopy(child))
    kind = note.find('type')
    if kind is not None:
        kind.set('size', 'full')
    technical = source.find('notations/technical[fret]')
    if technical is None or source.get('print-object') == 'no':
        note.set('print-object', 'no')
    else:
        write(note, (technical.findtext('string'), technical.findtext('fret')))
        for mark in source.findall('notations/technical/*'):
            if mark in links:
                note.find('notations/technical').append(deepcopy(mark))
        for slide in source.findall('notations/slide'):
            if slide in links:
                note.find('notations').append(deepcopy(slide))
    return note


def project(root, pitches):
    """Link the original concert-pitch staff to a silent, evidence-only TAB part."""
    parts = root.findall('part')
    if len(parts) != 1 or parts[0].get('id') != 'P1':
        return
    standard = parts[0]
    if (standard.find('.//staves') is not None or standard.find('.//unpitched') is not None
            or standard.find('.//technical/fret') is None):
        return
    element(root.find('identification/miscellaneous'), 'miscellaneous-field', 'P2',
            name='score-reader-paired-tab')
    definitions = root.find('part-list')
    name = definitions.find('score-part/part-name')
    if name.text == 'Staff 1':
        name.text = 'Guitar'
    bracket = ET.Element('part-group', type='start', number='1')
    element(bracket, 'group-symbol', 'bracket')
    element(bracket, 'group-barline', 'yes')
    definitions.insert(0, bracket)
    element(element(definitions, 'score-part', id='P2'), 'part-name', 'TAB')
    element(definitions, 'part-group', type='stop', number=1)
    tab = element(root, 'part', id='P2')
    links = _visible_links(standard)
    for index, source in enumerate(standard.findall('measure')):
        measure = ET.SubElement(tab, 'measure', source.attrib.copy())
        opening = source.find('attributes')
        for item in source:
            if item.tag in ('print', 'backup', 'forward', 'barline'):
                measure.append(deepcopy(item))
            elif item.tag == 'note':
                measure.append(_tab_note(item, links))
            elif item is opening:
                attributes = element(measure, 'attributes')
                for child in item:
                    if child.tag in ('divisions', 'key', 'time'):
                        attributes.append(deepcopy(child))
                if index == 0:
                    _tuning(attributes, pitches)
                for style in item.findall('measure-style'):
                    attributes.append(deepcopy(style))
