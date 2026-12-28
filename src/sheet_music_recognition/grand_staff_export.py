# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Preserve a physically braced pair in the exported written score."""

import xml.etree.ElementTree as ET


def _pair(page):
    pair = page.get('printedGrandStaff')
    fields = ('upperStaffIndex', 'lowerStaffIndex', 'staffCount')
    if not isinstance(pair, dict) or pair.keys() != set(fields) or any(type(pair[key]) is not int for key in fields):
        return None
    upper, lower, count = (pair[key] for key in fields)
    if not 2 <= count <= 16 or not 0 <= upper < lower < count or lower != upper + 1:
        return None
    score = page.get('score', {})
    native = [*score.get('notes', ()), *score.get('rests', ())]
    if (not all(isinstance(row, dict) and type(row.get('staffIndex')) is int
                and type(row.get('staffCount')) is int and row['staffCount'] == count for row in native)
            or not {upper, lower}.issubset({row['staffIndex'] for row in native})):
        return None
    return upper, lower, count


def _empty_edge(page):
    """Require a decoded zero clock, with no printed or performance evidence."""
    if (page.get('measureBeats') != [] or page.get('events') != []
            or type(page.get('totalBeats')) not in (int, float) or page['totalBeats'] != 0):
        return False
    metadata = {'schemaVersion', 'width', 'height', 'score', 'sourcePage', 'initialMeter',
                'initialKeyFifths', 'modelSha256', 'paperWhitening', 'warnings',
                'events', 'totalBeats', 'measureBeats', 'tablatureWarnings'}
    if page.keys() - metadata or page.get('tablatureWarnings', []) != []:
        return False
    score = page.get('score')
    if not isinstance(score, dict) or score.get('notes') != []:
        return False
    for key, value in score.items():
        if key in ('beamSource', 'slurSource', 'tremoloSource', 'clockContextSource'):
            if not isinstance(value, dict):
                return False
            ignored = ('origin', 'missing') if key == 'clockContextSource' else ()
            if any(item for field, item in value.items() if field not in ignored):
                return False
        elif key == 'firstMeasureNumber':
            if type(value) is not int or value != 0:
                return False
        elif key == 'openingPickup':
            if value is not False:
                return False
        elif value != []:
            return False
    return True


def roster_pages(pages):
    """Use outer spacers only as page metadata. Never bridge an internal gap."""
    start, end = 0, len(pages)
    while start < end and _empty_edge(pages[start]):
        start += 1
    while end > start and _empty_edge(pages[end - 1]):
        end -= 1
    return pages[start:end] if start or end != len(pages) else pages


def pairing_context(pages):
    pages = roster_pages(pages)
    return pages, _common_pair(pages)


def _common_pair(pages):
    pair = _pair(pages[0]) if pages else None
    return pair if pair is not None and all(_pair(page) == pair for page in pages[1:]) else None


def _insert(node, tag, value, following=()):
    marker = ET.Element(tag)
    marker.text = str(value)
    after = next((i for i, child in enumerate(node) if child.tag in following), len(node))
    node.insert(after, marker)


def _staff_element(node, staff):
    if node.tag == 'note':
        _insert(node, 'staff', staff, ('beam', 'notations', 'lyric', 'play', 'listen'))
    elif node.tag == 'direction':
        _insert(node, 'staff', staff, ('sound', 'listening'))
    elif node.tag == 'forward':
        _insert(node, 'staff', staff)
    elif node.tag == 'attributes':
        for field in (*node.findall('clef'), *node.findall('measure-style')):
            field.set('number', str(staff))


def _voice_ids(part):
    return {int(voice.text) for voice in part.findall('measure/*/voice')}


def has_complete_pair(pages):
    return pairing_context(pages)[1] == (0, 1, 2)


def _fit_wedges(upper_bars, lower_bars):
    """Reserve each wedge in both XML order and score time before joining.

    Directions are written at each lane's bar origin, before its notes.
    Following a backup, a lower start can precede an already serialized
    stop in score time. Conversely an upper start can precede a pending
    lower stop in XML even when the spans merely touch in score time.
    """
    active, released, edits = {}, {}, []
    pending = len(upper_bars), 0
    slots = tuple(map(str, range(1, 17)))
    for index, pair in enumerate(zip(upper_bars, lower_bars)):
        for staff, measure in enumerate(pair):
            for direction in measure.findall('direction'):
                for wedge in direction.findall('direction-type/wedge'):
                    number = wedge.get('number', '1')
                    owner = staff, number
                    position = index, int(direction.findtext('offset', '0'))
                    if wedge.get('type') == 'stop':
                        assigned = active.pop(owner, None)
                        if assigned is None:
                            return False
                        released[assigned] = position
                    else:
                        assigned = next((slot for slot in (number, *slots)
                                         if released.get(slot, (-1, 0)) <= position), None)
                        if assigned is None or owner in active:
                            return False
                        released[assigned] = pending
                        active[owner] = assigned
                    if assigned != number:
                        edits.append((wedge, assigned))
    if active:
        return False
    for wedge, assigned in edits:
        wedge.set('number', assigned)
    return True


def join(root, pages, bars, divisions, labels, *, independent_pulses=(), braced_accompaniment=False):
    """Join complete proven pairs while retaining each lane's independently rendered clock."""
    if braced_accompaniment:
        pair = (1, 2, 3)  # The continuing accompaniment has already been projected to these lanes.
    else:
        _, pair = pairing_context(pages)
    if pair is None:
        return
    upper_index, lower_index, count = pair
    upper_id, lower_id = f'P{upper_index+1}', f'P{lower_index+1}'
    parts = {part.get('id'): part for part in root.findall('part')}
    if count == 2 and list(parts) != [upper_id, lower_id]:
        return
    if count > 2 and {upper_id, lower_id}.intersection(independent_pulses):
        return
    upper, lower = parts.get(upper_id), parts.get(lower_id)
    if upper is None or lower is None:
        return
    upper_bars, lower_bars = upper.findall('measure'), lower.findall('measure')
    if len(upper_bars) != len(bars) or len(lower_bars) != len(bars):
        raise ValueError('Printed grand staff has mismatched written measure timelines')
    if not _fit_wedges(upper_bars, lower_bars):
        # Both original parts remain independently writable.
        return
    first_lower_voice = max(_voice_ids(upper), default=0) + 1
    voices = {voice: index for index, voice in enumerate(sorted(_voice_ids(lower)), first_lower_voice)}
    for index, (a, b, bar) in enumerate(zip(upper_bars, lower_bars, bars)):
        top_attributes, bottom_attributes = a[0], b[0]
        if (a.get('number') != b.get('number') or top_attributes.tag != 'attributes'
                or bottom_attributes.tag != 'attributes'
                or any(attrs.findtext('divisions') != str(divisions)
                       for attrs in (top_attributes, bottom_attributes))):
            raise ValueError('Printed grand staff has incompatible written measures')
        repeated_tempos = {ET.tostring(node) for node in a
                           if node.find('direction-type/metronome') is not None
                           or (node.tag == 'sound' and 'tempo' in node.attrib)}
        for node in a:
            _staff_element(node, 1)
        _staff_element(bottom_attributes, 2)
        if index == 0:
            _insert(top_attributes, 'staves', 2, ('clef', 'measure-style'))
            _insert(top_attributes, 'part-symbol', 'brace', ('clef', 'measure-style'))
        for clef in bottom_attributes.findall('clef'):
            position = next((i for i, node in enumerate(top_attributes) if node.tag == 'measure-style'),
                            len(top_attributes))
            top_attributes.insert(position, clef)
        top_attributes.extend(bottom_attributes.findall('measure-style'))
        barline = a.find('barline[@location="right"]')
        if barline is not None:
            a.remove(barline)
        ET.SubElement(ET.SubElement(a, 'backup'), 'duration').text = str(bar['length'])
        for node in list(b)[1:]:
            if node.tag == 'barline' or (node.tag in ('direction', 'sound') and ET.tostring(node) in repeated_tempos):
                continue
            _staff_element(node, 2)
            voice = node.find('voice')
            if voice is not None:
                voice.text = str(voices[int(voice.text)])
            a.append(node)
        if barline is not None:
            a.append(barline)
    part_list = root.find('part-list')
    part_list.remove(part_list.find(f'score-part[@id="{lower_id}"]'))
    # The brace conveys the layout. Only print an unambiguous source caption.
    names = {labels[key] for i in (upper_index, lower_index) for key in ((i, count), i) if key in labels}
    part_list.find(f'score-part[@id="{upper_id}"]/part-name').text = names.pop() if len(names) == 1 else ''
    root.remove(lower)
    return True
