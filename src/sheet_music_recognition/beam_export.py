# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Project retained printed beams onto the MusicXML notes that own their stems."""

from bisect import bisect_left, bisect_right
from collections import defaultdict
from dataclasses import dataclass
from itertools import accumulate
from xml.etree.ElementTree import Element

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

    @property
    def levels(self):
        return _BEAM_LEVELS.get(self.node.findtext('type'), 0)

    def precedes(self, other):
        if self.end != other.start:
            return False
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
                    or not left.precedes(right)):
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
