# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Retain basic source marks without interpreting ornament or guitar-effect bits."""
import xml.etree.ElementTree as ET

SYMBOLS = ((1, 'accent'), (2, 'strong-accent'), (4, 'staccato'),
           (8, 'tenuto'), (16, 'staccatissimo'))
MASK = 31
GRACE = 1 << 15
GRACE_SLASH = 1 << 31


def _source_note(page, index):
    # Main emits one event per raw head, in the same order. Edited or partial
    # event lists cannot borrow marks from a different source slot.
    events = page['events']
    notes = page.get('score', {}).get('notes', [])
    if len(notes) != len(events):
        return None
    event, source = events[index], notes[index]
    fields = ('measureIndex', 'staffIndex', 'staffCount')
    if (type(event.get('sourceNoteIndex', index)) is not int
            or event.get('sourceNoteIndex', index) != index
            or any(key not in event or key not in source or event[key] != source[key] for key in fields)):
        return None
    return source


def stem_direction(page, index):
    source = _source_note(page, index)
    stem = source.get('stemDirection') if source is not None else None
    return stem if type(stem) is int and stem in (-1, 1) else 0


def source_flags(page, index):
    source = _source_note(page, index)
    flags = source.get('articulations', 0) if source is not None else 0
    if (type(flags) is not int or not -GRACE_SLASH <= flags < GRACE_SLASH
            or flags < 0 and (flags == -1 or not flags & GRACE)):
        raise ValueError('Invalid retained articulation flags')
    return flags & 0xffffffff


def retained(page, index):
    return source_flags(page, index) & MASK


def duration_gate(flags):
    if flags & 16:
        return .28
    if flags & 4:
        return .75 if flags & 8 else .5
    return 1.


def bind_performance_gates(document):
    """Bind source marks before navigation and clock projection change note indices."""
    pages = []
    for page in document['pages']:
        events = []
        for index, event in enumerate(page['events']):
            marks = retained(page, index)
            if marks & (1 | 2 | 4 | 16) or '_articulationGate' in event or '_writtenEmphasis' in event:
                gate = duration_gate(marks)
                emphasis = 1.25 if marks & 2 else .8 if marks & 1 else 0.
                event = dict(event)
                event.pop('_articulationGate', None)
                event.pop('_writtenEmphasis', None)
                if gate < 1:
                    event['_articulationGate'] = gate
                if emphasis and event.get('kind', 'PITCHED') == 'PITCHED':
                    event['_writtenEmphasis'] = emphasis
            events.append(event)
        pages.append(dict(page, events=events))
    return dict(document, pages=pages)


def chord_marks(chord, start):
    """Common shared-stem glyphs appear once; differing head marks survive."""
    flags = [n.get('retainedArticulations', 0) if start == n['start'] else 0 for n in chord]
    common = MASK
    for value in flags:
        common &= value
    result = [value if i == 0 else value & ~common for i, value in enumerate(flags)]
    groups = {-1: [], 1: []}
    for i, note in enumerate(chord):
        stem = note.get('retainedStemDirection', 0)
        if start == note['start'] and stem in groups:
            groups[stem].append(i)
    if sum(len(group) for group in groups.values()) < len(chord) or all(groups.values()):
        for group in groups.values():
            if all(flags[i] & 1 for i in group):
                for i in group[1:]:
                    result[i] &= ~1
    return result


def write(notation, flags):
    articulations = notation.find('articulations')
    if articulations is None:
        articulations = ET.SubElement(notation, 'articulations')
    for bit, tag in SYMBOLS:
        if flags & bit:
            ET.SubElement(articulations, tag, {'type': 'up'} if bit == 2 else {})
