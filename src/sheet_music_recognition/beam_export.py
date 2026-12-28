# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Project retained printed beams onto the MusicXML notes that own their stems."""

from bisect import bisect_left, bisect_right
from collections import defaultdict
from dataclasses import dataclass
from itertools import accumulate, groupby
from xml.etree.ElementTree import Element, SubElement

from .musicxml_notation import note_type
from .typed_events import unique_event_indexes

_BEAM_LEVELS = {
    name: index for index, name in enumerate(
        ('eighth', '16th', '32nd', '64th', '128th', '256th', '512th', '1024th'), start=1)
}


def bind(source, events):
    """Map physical source columns to unambiguous events in the current page."""
    if not source['groups']:
        return []
    origins = defaultdict(list)
    for index, origin in enumerate(source['noteOrigins']):
        if origin is not None:
            origins[origin['pageIndex'], origin['noteIndex']].append(index)
    emitted = unique_event_indexes(events)
    groups = []
    for group in source['groups']:
        columns = []
        for column in group['columns']:
            identities = []
            for anchor in column['members']:
                owners = origins[anchor['pageIndex'], anchor['noteIndex']]
                if len(owners) != 1:
                    break
                event = emitted.get(owners[0])
                if event is None:
                    break
                identities.append(event)
            else:
                columns.append(tuple(identities))
                continue
            columns.append(())
        groups.append((columns, group['bridges'], group['hooks']))
    return groups


def physical_beam_runs(groups, source_groups, events):
    """Preserve the original same-staff runs for voice and duration evidence."""
    runs = []
    for group, source in zip(groups, source_groups, strict=True):
        columns, rails, hooks = group
        cuts = []
        lanes = []
        if len(columns) >= 3 and source.get('tupletMark') is None:
            for column, original in zip(columns, source['columns'], strict=True):
                if not column or len(column) != len(original['members']):
                    break
                local = {(events[i].get('measureIndex'), events[i].get('staffCount'), events[i].get('staffIndex'))
                         for i in column}
                if len(local) != 1:
                    break
                lane = next(iter(local))
                if (type(lane[0]) is not int or lane[1] != 3 or lane[2] not in (1, 2)
                        or lanes and lane[0] != lanes[0][0]):
                    break
                lanes.append(lane)
            if len(lanes) == len(columns):
                cuts = [i for i in range(1, len(lanes)) if lanes[i] != lanes[i-1]]
                if any(rails[i-1] != 1 for i in cuts):
                    cuts = []
        if not cuts:
            runs.append((group, source.get('tupletMark')))
            continue
        boundaries = [0, *cuts, len(columns)]
        for first, end in zip(boundaries, boundaries[1:]):
            if end - first >= 2:
                local_hooks = [dict(h, columnIndex=h['columnIndex']-first) for h in hooks
                               if first <= h['columnIndex'] < end]
                runs.append(((columns[first:end], rails[first:end-1], local_hooks), None))
    return runs


def opposed_attacks(groups, beamed_owners, bar_starts):
    """Reserve the upper voice first throughout a bar with opposed, beamed parts."""
    if not beamed_owners:
        return {}
    attacks = defaultdict(list)
    for (start, *_), chord in groups.items():
        attacks[start].append(chord)
    marked = set()
    orders = defaultdict(dict)
    for start, chords in attacks.items():
        if len(chords) != 2:
            continue
        first, second = chords
        stem = first[0]['retainedStemDirection']
        if (stem not in (-1, 1) or any(n['retainedStemDirection'] != stem for n in first)
                or any(n['retainedStemDirection'] != -stem for n in second)
                or any(n.get('retainedTremolo') or n.get('retainedVisualSize') == 'CUE'
                       for c in chords for n in c)):
            continue
        bar = bisect_right(bar_starts, start) - 1
        if any(n['sourceIdentity'] in beamed_owners for c in chords for n in c):
            marked.add(bar)
        # Keep the same ordering even where a printed beam begins off the beat.
        orders[bar][first[0]['sourceIdentity']] = -stem
        orders[bar][second[0]['sourceIdentity']] = stem
    return {i: order for bar in marked for i, order in orders[bar].items()}


def retain_voices(beams, groups, bar_starts, bar_ends):
    # Greedy assignment may switch voices after an independent sustain releases.
    # A whole printed run may stay in one of its current voices if that voice is free.
    if not beams:
        return
    chords = sorted(groups.items())
    starts = [key[0] for key, _ in chords]
    running_ends = list(accumulate((key[1] for key, _ in chords), max))
    owners = {frozenset(n['sourceIdentity'] for n in chord): i
              for i, (_, chord) in enumerate(chords)}
    for columns, bridges, _ in beams:
        if len(columns) < 2 or not all(mask & 1 for mask in bridges):
            continue
        members = [owners.get(frozenset(column)) for column in columns]
        if any(i is None for i in members) or len(set(members)) != len(columns):
            continue
        run = [chords[i] for i in members]
        start, end = run[0][0][0], run[-1][0][1]
        bar = bisect_right(bar_starts, start) - 1
        voices = list(dict.fromkeys(chord[0]['voice'] for _, chord in run))
        if (len(voices) == 1 or bar < 0 or end > bar_ends[bar]
                or any(left[0][1] != right[0][0] for left, right in zip(run, run[1:]))):
            continue
        states = (n for _, chord in run for n in chord)
        if any(n.get('durationFallback') or n.get('retainedTremolo')
               or n.get('retainedVisualSize') == 'CUE'
               or n.get('tie_start') or n.get('tie_stop') for n in states):
            continue
        for (attack, release, *_), chord in run:
            for note in chord:
                probe = Element('note')
                note_type(probe, release - attack, note)
                if probe.findtext('type') not in ('eighth', '16th', '32nd', '64th',
                                                  '128th', '256th', '512th', '1024th'):
                    break
            else:
                continue
            break
        else:
            members = set(members)
            reserved = {chords[i][1][0]['voice']
                        for i in range(bisect_right(running_ends, start), bisect_left(starts, end))
                        if i not in members and chords[i][0][1] > start}
            voice = next((v for v in voices if v not in reserved), None)
            if voice is not None:
                for _, chord in run:
                    for note in chord:
                        note['voice'] = voice


@dataclass(frozen=True)
class WrittenColumn:
    node: Element
    part: str
    bar: int
    voice: int
    start: int
    end: int
    grace_position: tuple[int, bool, int] | None = None
    printed_rest_start: int | None = None

    @property
    def levels(self):
        return _BEAM_LEVELS.get(self.node.findtext('type'), 0)

    def precedes(self, other, mask):
        if self.end != other.start:
            # Only a retained primary beam can span a literal short rest.
            return (mask == 1 and self.grace_position is None and other.grace_position is None
                    and self.end < other.start and other.printed_rest_start == self.end)
        if self.grace_position is None:
            return other.grace_position is None
        principal, after, position = self.grace_position
        return other.grace_position == (principal, after, position + 1)


def write(groups, rendered_columns):
    for owners, bridges, hooks in groups:
        columns = [rendered_columns.get(frozenset(heads)) for heads in owners]
        joins = []
        for mask, left, right in zip(bridges, columns, columns[1:]):
            if (left is None or right is None or left.part != right.part
                    or left.bar != right.bar or left.voice != right.voice
                    or not left.precedes(right, mask)):
                joins.append(0)
                continue
            joins.append(mask & ((1 << min(left.levels, right.levels)) - 1))
        edges = [0, *joins, 0]
        hook_levels = {(h['columnIndex'], h['level']): h['direction'].lower() + ' hook' for h in hooks}
        for index, column in enumerate(columns):
            if column is None:
                continue
            before, after = edges[index:index + 2]
            if not (before | after) & 1:
                continue
            node = column.node
            # MusicXML places beams after notehead/staff and before any notation.
            insertion = next((i for i, child in enumerate(node) if child.tag == 'notations'), len(node))
            for level in range(1, column.levels + 1):
                bit = 1 << (level - 1)
                if before & bit:
                    value = 'continue' if after & bit else 'end'
                elif after & bit:
                    value = 'begin'
                else:
                    value = hook_levels.get((index, level))
                if value:
                    beam = Element('beam', number=str(level))
                    beam.text = value
                    node.insert(insertion, beam)
                    insertion += 1


def _crossed_columns(nodes, marked):
    """Index marked attacks in written time, keeping all chord heads on one stem."""
    result = defaultdict(set)
    cursor = 0
    anchor = None
    for i, n in enumerate(nodes):
        if n.tag in ('backup', 'forward'):
            cursor += int(n.findtext('duration')) * (1 if n.tag == 'forward' else -1)
            anchor = None
        elif n.tag == 'note':
            if n.find('chord') is None:
                anchor, onset = i, cursor
                cursor += int(n.findtext('duration', '0'))
            if n in marked and anchor is not None:
                result[onset].add(anchor)
    return result


def _plain_gap(n, owner, step, allow_eighth):
    if (n.attrib or n.findtext('voice') != owner.findtext('voice')
            or n.findtext('staff') != owner.findtext('staff')):
        return False
    if n.tag == 'forward' and allow_eighth:
        return len(n) == 3 and n.findtext('duration') == str(step)
    if (n.tag != 'note' or [c.tag for c in n] != ['rest', 'duration', 'voice', 'type', 'staff']
            or len(n[0]) or n[0].attrib):
        return False
    return ((n.findtext('type') == '16th' and n.findtext('duration') == str(step))
            or (allow_eighth and n.findtext('type') == 'eighth' and n.findtext('duration') == str(2 * step)))


def _beam_exit(nodes, a, b, step):
    source, target = nodes[a], nodes[b]
    if (source.findtext('staff') != '1' or target.findtext('staff') != '2'
            or source.findtext('stem') != 'down' or target.findtext('stem') != 'up'
            or any(n.findtext('type') != '16th' or n.findtext('duration') != str(step)
                   or n.find('time-modification') is not None for n in (source, target))
            or target.find('beam') is not None or target.find('chord') is not None
            or b + 1 < len(nodes) and nodes[b + 1].find('chord') is not None):
        return None
    if [(r.get('number'), r.text) for r in source.findall('beam')] != [('1', 'end'), ('2', 'end')]:
        return None
    gap = a + 1
    while gap < b and nodes[gap].find('chord') is not None:
        gap += 1
    if (gap < b and _plain_gap(nodes[gap], source, step, True)
            and _plain_gap(nodes[b - 1], target, step, False)):
        return gap
    return None


def finish_crossed_beams(root, marked, divisions):
    """Continue a printed double beam through a staff change without moving pitches."""
    if not marked:
        return
    step = divisions // 4
    for measure in root.iter('measure'):
        if not any(n in marked for n in measure):
            continue
        nodes = list(measure)
        columns = _crossed_columns(nodes, marked)
        replacements = {}
        for start, sources in columns.items():
            targets = columns.get(start + step, ())
            if len(sources) != 1 or len(targets) != 1:
                continue
            a, b = next(iter(sources)), next(iter(targets))
            gap = _beam_exit(nodes, a, b, step)
            if gap is None:
                continue
            source, target, rest = nodes[a], nodes[b], nodes[gap]
            padding = Element('note', {'print-object': 'no'})
            for child in nodes[b - 1]:
                SubElement(padding, child.tag).text = child.text
            replacements[b] = [padding]
            replacements[gap] = [target]
            if rest.findtext('type') == 'eighth':
                rest.find('duration').text = str(step)
                rest.find('type').text = '16th'
                replacements[gap].append(rest)
            target.find('voice').text = source.findtext('voice')
            after_staff = list(target).index(target.find('staff')) + 1
            for i, rail in enumerate(source.findall('beam')):
                rail.text = 'continue'
                end = Element('beam', {'number': rail.get('number')})
                end.text = 'end'
                target.insert(after_staff + i, end)
        if replacements:
            measure[:] = [n for i, original in enumerate(nodes) for n in replacements.get(i, (original,))]


def finish_owned_crossings(root, groups, rendered_columns, divisions, printed_rests=(), *, part=None):
    """Join a literal adjacent eighth-note beam across a proven two-staff part.

    A moved head keeps its physical staff and original written onset. Its former
    lane receives invisible padding and the other lane must supply an exact,
    ordinary rest at that onset. No pitched attack or duration is synthesized.
    """
    parts = root.findall('part')
    braced_part = part is not None
    if part is None:
        if len(parts) != 1:
            return
        part = parts[0]
    elif part not in parts:
        return
    step = divisions // 2
    for owners, bridges, hooks in groups:
        if len(owners) != 2 or tuple(bridges) != (1,) or hooks:
            continue
        left, right = [rendered_columns.get(frozenset(heads)) for heads in owners]
        if (left is None or right is None or left.part == right.part
                or left.bar != right.bar or not left.precedes(right, 1)
                or left.end-left.start != step or right.end-right.start != step
                or left.grace_position is not None or right.grace_position is not None):
            continue
        a, b = left.node, right.node
        if ({a.findtext('staff'), b.findtext('staff')} != {'1', '2'}
                or any(n.findtext('type') != 'eighth' or n.find('beam') is not None
                       or n.find('time-modification') is not None for n in (a, b))):
            continue
        lower, upper = (a, b) if a.findtext('staff') == '2' else (b, a)
        moving = left if lower is a else right
        if any(start < moving.end and end > moving.start for start, end in printed_rests):
            continue
        if lower.find('chord') is not None or braced_part and lower.find('tie') is not None:
            continue
        measure = next((m for m in part.findall('measure') if lower in m and upper in m), None)
        if measure is None:
            continue
        nodes = list(measure)
        index = nodes.index(lower)
        if index + 1 < len(nodes) and nodes[index+1].find('chord') is not None:
            continue
        cursor = 0
        upper_voice = upper.findtext('voice')
        rest = None
        # Use the physical MusicXML cursor (backups reset it) to match a gap on
        # the upper voice, not a neighboring voice's rest or a printed symbol.
        starts = {}
        for node in nodes:
            if node.tag in ('backup', 'forward'):
                cursor += int(node.findtext('duration')) * (1 if node.tag == 'forward' else -1)
            elif node.tag == 'note' and node.find('chord') is None:
                starts[node] = cursor
                cursor += int(node.findtext('duration', '0'))
        if lower not in starts or upper not in starts:
            continue
        for node, start in starts.items():
            if start == starts[lower] and node is not lower and (
                    not node.attrib and node.findtext('voice') == upper_voice
                    and node.findtext('staff') == '1' and node.findtext('duration') == str(step)
                    and node.findtext('type') == 'eighth'
                    and [child.tag for child in node] == ['rest', 'duration', 'voice', 'type', 'staff']
                    and not node[0].attrib and not len(node[0])):
                if rest is not None:
                    rest = None
                    break
                rest = node
        if rest is None or abs(starts[lower]-starts[upper]) != step:
            continue
        padding = Element('note', {'print-object': 'no'})
        SubElement(padding, 'rest')
        for tag in ('duration','voice','type','staff'):
            SubElement(padding,tag).text = lower.findtext(tag)
        lower.find('voice').text = upper_voice
        for node, value in ((a,'begin'),(b,'end')):
            beam = Element('beam', {'number':'1'})
            beam.text = value
            node.insert(list(node).index(node.find('staff'))+1,beam)
        measure[:] = [lower if n is rest else padding if n is lower else n for n in nodes]


def finish_owned_piano_chains(part, groups, rendered_columns, printed_rests=()):
    """Render a complete anchored cross-staff chain within the joined piano."""
    measures = {node: measure for measure in part.findall('measure') for node in measure}
    for group in groups:
        owners, rails, _ = group
        if not 3 <= len(owners) <= 32 or not all(len(c) == 1 for c in owners):
            continue
        columns = [rendered_columns.get(frozenset(c)) for c in owners]
        if any(c is None or c.grace_position is not None or c.node.find('chord') is not None
               or c.node.find('time-modification') is not None for c in columns):
            continue
        if any(a.end != b.start or not a.precedes(b, mask) or
               mask >= 1 << min(a.levels, b.levels) for a, b, mask in zip(columns, columns[1:], rails)):
            continue
        measure = measures.get(columns[0].node)
        if measure is None or any(measures.get(c.node) is not measure for c in columns):
            continue
        staffs = [c.node.findtext('staff') for c in columns]
        if set(staffs) != {'1', '2'}:
            continue
        upper = {c.node.findtext('voice') for c, staff in zip(columns, staffs) if staff == '1'}
        lower = {c.node.findtext('voice') for c, staff in zip(columns, staffs) if staff == '2'}
        if len(upper) != 1 or len(lower) != 1 or upper == lower:
            continue
        voice = next(iter(upper))
        cursor = 0
        starts = {}
        nodes = list(measure)
        for node in nodes:
            if node.tag in ('backup', 'forward'):
                cursor += int(node.findtext('duration')) * (1 if node.tag == 'forward' else -1)
            elif node.tag == 'note' and node.find('chord') is None and node.find('grace') is None:
                starts[node] = cursor
                cursor += int(node.findtext('duration'))
        origin = starts.get(columns[0].node, -1) - columns[0].start
        if any(starts.get(c.node, -1) != c.start + origin or
               int(c.node.findtext('duration', '0')) != c.end - c.start for c in columns):
            continue
        upper_gaps = {}
        for node, start in starts.items():
            if (not node.attrib and node.findtext('voice') == voice and node.findtext('staff') == '1'
                    and [child.tag for child in node][:3] == ['rest', 'duration', 'voice']
                    and all(child.tag in ('rest', 'duration', 'voice', 'type', 'dot', 'staff') for child in node)
                    and not node[0].attrib and not len(node[0])):
                upper_gaps.setdefault(start, []).append(node)
        changes = {}
        admitted = True
        for staff, run in groupby(zip(staffs, columns), key=lambda value: value[0]):
            if staff != '2':
                continue
            chain = [column for _, column in run]
            if any(c.node.find('tie') is not None or
                   (nodes.index(c.node) + 1 < len(nodes) and nodes[nodes.index(c.node) + 1].find('chord') is not None)
                   for c in chain):
                admitted = False
                break
            left, right = chain[0].start, chain[-1].end
            if any(start < right and end > left for start, end in printed_rests):
                admitted = False
                break
            gaps = []
            position = left + origin
            while position < right + origin:
                choices = upper_gaps.get(position, ())
                if len(choices) != 1:
                    break
                duration = int(choices[0].findtext('duration'))
                if duration <= 0:
                    break
                gaps.append(choices[0])
                position += duration
            if not gaps or position != right + origin:
                admitted = False
                break
            changes[gaps[0]] = [c.node for c in chain]
            changes.update({gap: [] for gap in gaps[1:]})
            for c in chain:
                pad = Element('forward')
                for tag in ('duration', 'voice', 'staff'):
                    SubElement(pad, tag).text = c.node.findtext(tag)
                changes[c.node] = [pad]
        if not admitted:
            continue
        for column in columns:
            column.node.find('voice').text = voice
            for beam in column.node.findall('beam'):
                column.node.remove(beam)
        measure[:] = [n for node in nodes for n in changes.get(node, (node,))]
        # Reuse normal rail/hook output now that every column belongs to one voice.
        rebound = {frozenset(c): WrittenColumn(column.node, 'piano', column.bar, int(voice),
                   column.start, column.end) for c, column in zip(owners, columns)}
        write([group], rebound)
