# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""MusicXML element construction and exact written duration notation."""

from fractions import Fraction
from functools import lru_cache
from math import gcd
import math
import xml.etree.ElementTree as ET

DIVISIONS = 10080  # Exact common binary values and triplet/quintuplet/septuplet subdivisions.


PULSE_TYPES = ('whole', 'half', 'quarter', 'eighth', '16th', '32nd', '64th',
               '128th', '256th', '512th', '1024th')
# 128ths are the smallest binary notes with an integral number of ticks.
_BINARY_TYPES = {1 << i: name for i, name in enumerate(PULSE_TYPES) if 4 * DIVISIONS % (1 << i) == 0}
_WRITTEN_VALUES = frozenset(Fraction(DIVISIONS * numerator, denominator)
                            for denominator in _BINARY_TYPES for numerator in (4, 6, 7))
_BINARY_VALUES = tuple(sorted((int(v) for v in _WRITTEN_VALUES if v.denominator == 1), reverse=True))


def element(parent, tag, value=None, **attributes):
    node = ET.SubElement(parent, tag, {key: str(value) for key, value in attributes.items()})
    if value is not None:
        node.text = str(value)
    return node


def ticks(value):
    if not isinstance(value, (int, float)) or not math.isfinite(value) or value < 0:
        raise ValueError("MusicXML needs finite, nonnegative event times")
    return round(value * DIVISIONS)


def note_type(node, duration, event=None):
    pulse = event.get('boundedBeamPulse') if event else None
    if pulse:
        count, actual, normal = (pulse[k] for k in ('beamCount', 'actual', 'normal'))
        value = DIVISIONS // (1 << count)
        if duration * actual != value * normal:
            placement = event.get('writtenPlacement')
            if not placement or value * normal % actual == 0:
                return
            at = placement['onsetBeats']
            if duration != round(at * DIVISIONS + value * normal / actual) - round(at * DIVISIONS):
                return
        element(node, 'type', '64th' if count == 4 else '16th')
        modification = element(node, 'time-modification')
        element(modification, 'actual-notes', actual)
        element(modification, 'normal-notes', normal)
        return
    actual = event.get('tupletActualNotes', 1) if event else 1
    normal = event.get('tupletNormalNotes', 1) if event else 1
    if (type(actual) is not int or type(normal) is not int or actual not in (1,2,3,4,5,6,7,9)
            or not 1 <= normal <= 16 or actual == 1 and normal != 1
            or actual == 9 and normal not in (4, 8)):
        raise ValueError('Unsupported explicit tuplet ratio')
    if actual == 1 and duration >= 8 * DIVISIONS:
        for beats, name in ((8, 'breve'), (16, 'long'), (32, 'maxima')):
            for dots, scale in enumerate((1, 1.5, 1.75)):
                if duration == beats * DIVISIONS * scale:
                    element(node, 'type', name)
                    for _ in range(dots):
                        element(node, 'dot')
                    return
    if actual != 1:
        for denominator, name in _BINARY_TYPES.items():
            base = DIVISIONS * 4 // denominator
            for dots, scale in ((0,1), (1,1.5), (2,1.75)):
                if abs(duration - base*scale*normal/actual) <= 1:
                    element(node, 'type', name)
                    for _ in range(dots):
                        element(node, 'dot')
                    modification = element(node, 'time-modification')
                    element(modification, 'actual-notes', actual)
                    element(modification, 'normal-notes', normal)
                    return
        return  # An explicit ratio must not silently become ordinary or a different tuplet.
    for denominator, name in _BINARY_TYPES.items():
        base = DIVISIONS * 4 // denominator
        for dots, scale in ((0, 1), (1, 1.5), (2, 1.75)):
            if abs(duration - base * scale) <= 1:
                element(node, 'type', name)
                for _ in range(dots):
                    element(node, 'dot')
                return
        for actual, normal in ((3, 2), (5, 4), (7, 4)):
            if abs(duration - base * normal / actual) <= 1:
                element(node, 'type', name)
                modification = element(node, 'time-modification')
                element(modification, 'actual-notes', actual)
                element(modification, 'normal-notes', normal)
                return


@lru_cache(maxsize=256)
def exact_written_parts(duration, values):
    """Fewest exact glyphs from a proved duration vocabulary; no clock rounding."""
    if not values or duration <= 0:
        return None
    quantum = 0
    for value in values:
        quantum = gcd(quantum, value)
    if duration % quantum:
        return None
    target = duration // quantum
    units = tuple(value // quantum for value in values)
    unreachable = target + 1
    count, choice = [unreachable] * (target + 1), [0] * (target + 1)
    count[0] = 0
    for amount in range(1, target + 1):
        for unit in units:
            if unit <= amount and count[amount-unit] + 1 < count[amount]:
                count[amount], choice[amount] = count[amount-unit] + 1, unit
    if not choice[target]:
        return None
    parts = []
    while target:
        parts.append(choice[target] * quantum)
        target -= choice[target]
    return tuple(sorted(parts, reverse=True))


def duration_parts(duration, events=()):
    """Split exact composite spans while retaining each head's explicit ratio."""
    heads = tuple(events) or (None,)
    probes = []
    for event in heads:
        probe = ET.Element('note')
        note_type(probe, duration, event)
        probes.append(probe)
    if all(probe.find('type') is not None for probe in probes):
        return (duration,)
    if any(event and event.get('tupletActualNotes', 1) != 1 for event in heads):
        common = None
        shortest = 0
        for event in heads:
            actual = event.get('tupletActualNotes', 1) if event else 1
            normal = event.get('tupletNormalNotes', 1) if event else 1
            shortest = max(shortest, Fraction(DIVISIONS * normal, 16 * actual))
            values = {int(value * normal / actual) for value in _WRITTEN_VALUES
                      if (value * normal / actual).denominator == 1}
            common = values if common is None else common & values
        # Prefer a cover without 128ths when equally few ties suffice.
        values = tuple(sorted(common, reverse=True))
        parts = exact_written_parts(duration, values)
        if parts and parts[-1] < shortest:
            simpler = exact_written_parts(duration, tuple(v for v in values if v >= shortest))
            if simpler and len(simpler) == len(parts):
                return simpler
        return parts if parts is not None else (duration,)
    # Only split exact multiples of the smallest binary note.
    if duration % _BINARY_VALUES[-1]:
        return (duration,)
    parts, remaining = [], duration
    while remaining:
        value = next(v for v in _BINARY_VALUES if v <= remaining)
        parts.append(value)
        remaining -= value
    return tuple(parts)


def nested_sextuplets(ordered, literal_edges):
    """Validate the one-rest outer triplet and six explicitly scaled inner attacks."""
    groups = {}
    member = DIVISIONS // 9
    eighth = DIVISIONS // 3
    for i in range(1, len(ordered) - 5):
        first = ordered[i][0][0]
        rest = first - eighth
        if ordered[i - 1][0][1] != rest or rest not in literal_edges or first not in literal_edges:
            continue
        for j, ((start, end), heads) in enumerate(ordered[i:i+6]):
            if (len(heads) != 1 or (start, end) != (first + j * member, first + (j + 1) * member)
                    or heads[0]['start'] != start or heads[0]['end'] != end
                    or not heads[0]['retainedTupletRatio']
                    or (heads[0].get('tupletActualNotes'), heads[0].get('tupletNormalNotes')) != (9, 4)):
                break
        else:
            groups[first] = rest, first + 6 * member
    return groups


def nested_tuplet_mark(note, number, edge, counts=None, base_type=None):
    notation = note.find('notations')
    if notation is None:
        notation = element(note, 'notations')
    mark = element(notation, 'tuplet', type=edge, number=number)
    if counts:
        mark.set('show-number', 'actual')
        mark.set('bracket', 'yes' if number == 1 else 'no')
        for field, count in zip(('tuplet-actual', 'tuplet-normal'), counts):
            count_node = element(mark, field)
            element(count_node, 'tuplet-number', count)
            element(count_node, 'tuplet-type', base_type)


def write_inferred_tuplets(elements, eligible):
    """Give complete, contiguous ratio groups explicit visual endpoints."""
    group = []
    ratio = None
    elapsed = 0
    printed = False
    for index, note in enumerate(elements):
        if note.tag == 'note' and (note.find('chord') is not None or note.find('grace') is not None):
            continue
        mark = note.find('notations/tuplet')
        modification = note.find('time-modification')
        candidate = None
        if mark is not None:
            printed = mark.get('type') == 'start'
        elif (note.tag == 'note' and not printed and modification is not None
              and (note in eligible or note.find('rest') is not None)):
            actual = int(modification.findtext('actual-notes'))
            normal = int(modification.findtext('normal-notes'))
            if actual != normal:
                candidate = actual, normal
        if candidate != ratio or candidate is None:
            group.clear()
            elapsed = 0
            ratio = candidate
        if candidate is None:
            continue
        group.append(note)
        elapsed += int(note.findtext('duration'))
        denominator, remainder = divmod(DIVISIONS * 4 * candidate[1], elapsed)
        # Require an exact binary base unit. Mixed written values may add up to
        # that unit, including tied fragments and rests.
        if (len(group) >= 2 and not remainder and denominator in _BINARY_TYPES
                and any(member in eligible for member in group)):
            # Half of a run of four or six can also total an exact binary
            # pulse. Prefer a complete equal-value group when it is present.
            actual, normal = candidate
            if actual in (4, 6) and len(group) * 2 == actual:
                run = group + elements[index + 1:index + 1 + len(group)]
                if len(run) == actual and all(
                        member in eligible and member.find('pitch') is not None
                        and member.find('chord') is None and member.find('tie') is None
                        and member.find('notations/tuplet') is None and member.find('dot') is None
                        and member.findtext('duration') == note.findtext('duration')
                        and member.findtext('time-modification/actual-notes') == str(actual)
                        and member.findtext('time-modification/normal-notes') == str(normal)
                        for member in run):
                    continue
            show_ratio = (actual == 3 and normal != 2 or actual == 4 and normal == 3
                          or actual in (5, 6, 7) and normal != 4)
            normal_type = _BINARY_TYPES[denominator]
            for member in group:
                if member.findtext('type') != normal_type or member.find('dot') is not None:
                    element(member.find('time-modification'), 'normal-type', normal_type)
            for endpoint, kind in ((group[0], 'start'), (group[-1], 'stop')):
                notations = endpoint.find('notations')
                if notations is None:
                    notations = element(endpoint, 'notations')
                attrs = {'bracket': 'yes', 'show-number': 'both' if show_ratio else 'actual'} if kind == 'start' else {}
                element(notations, 'tuplet', type=kind, number=1, **attrs)
            group.clear()
            elapsed = 0
