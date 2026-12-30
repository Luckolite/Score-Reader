# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Bind printed wedge fragments by their detector-owned endpoints before projection."""
from collections import defaultdict
from itertools import chain
import struct

from .navigation import source_pages_adjacent
from .technique_export import position
from .typed_events import MAX_PACKED_STAFF_COUNT


def _successor(left, right):
    if (not left.get('measureBeats') or not right.get('measureBeats')
            or not source_pages_adjacent(left, right)):
        return False
    a, b = left['score'], right['score']
    start, stop = a.get('firstMeasureNumber', 0), b.get('firstMeasureNumber', 0)
    if (type(start) is not int or type(stop) is not int or min(start, stop) < 0
            or b.get('openingPickup') or stop == 1):
        return False
    pickup = a.get('openingPickup', False)
    bars = len(left['measureBeats'])
    spans = left.get('printedMeasureContinuations', [])
    if (not isinstance(spans, list) or any(type(i) is not int or not 0 < i < bars for i in spans)
            or len(set(spans)) != len(spans)):
        return False
    bars -= len(spans)
    return stop == 0 or not pickup and start == 0 or (0 if pickup else start) + bars == stop


def _topology(score):
    owners = defaultdict(set)
    for item in chain(score.get('notes', ()), score.get('rests', ())):
        count, staff = item.get('staffCount'), item.get('staffIndex')
        if (type(count) is not int or type(staff) is not int
                or not 0 <= staff < count <= MAX_PACKED_STAFF_COUNT):
            return None
        owners[count].add(staff)
    if len(owners) != 1:
        return None
    return next(iter(owners.items()))


def _edges(page, side):
    score = page.get('score', {})
    source = 'printed-hairpin-edge:' + side
    events = defaultdict(list)
    for event in score.get('expressiveEvents', ()):
        if (isinstance(event, dict) and isinstance(event.get('eventId'), str)
                and event['eventId'].startswith(source + ':')):
            events[event['eventId']].append(event)
    if not events:
        return {}
    topology = _topology(score)
    if not topology:
        return {}
    total, staffs = topology
    edges = defaultdict(list)
    rows = defaultdict(list)
    levels = defaultdict(list)
    for index, change in enumerate(score.get('dynamicChanges', ())):
        if not isinstance(change, dict):
            continue
        bar, staff, count, sign = (change.get(k) for k in ('measureIndex', 'staffIndex', 'staffCount', 'direction'))
        x, shared = position(change.get('positionInMeasure')), change.get('sharedStaffs', False)
        if (type(count) is not int or count != total or type(staff) is not int or staff not in staffs
                or type(shared) is not bool or type(bar) is not int or x is None or type(sign) is not int):
            continue
        rows[staff, shared].append((bar, x))
        if not sign:
            levels[staff].append((bar, x))
        if (sign not in (-1, 1) or change.get('fixedTarget', False) is not False
                or shared and staff+1 not in staffs):
            continue
        if side == 'in':
            if bar != 0 or x > position(.05):
                continue
        else:
            end = position(change.get('endPosition'))
            if (change.get('endMeasureIndex') != len(page['measureBeats'])-1
                    or end is None or end < position(.95)):
                continue
        bits = struct.unpack('>i', struct.pack('>f', x))[0]
        matches = events.get(f'{source}:lexical-dynamic:{bar}:{bits}:{staff}:{count}:{sign}', ())
        if len(matches) != 1:
            continue
        event = matches[0]
        if (event.get('scope') != 'UNRESOLVED' or event.get('staffIndex') != staff
                or event.get('staffCount') != count or not isinstance(event.get('qualifierText'), str)
                or any(event.get(k) is not None for k in ('start', 'end', 'targetEventId'))
                or event.get('kind') != ('CRESCENDO' if sign > 0 else 'DIMINUENDO')
                or not any(e.get('sourceId') == source and e.get('staffIndex') == staff
                           and e.get('staffCount') == count for e in event.get('evidence', ()))):
            continue
        try:
            opening = float(event.get('qualifierText'))
        except (TypeError, ValueError, OverflowError):
            continue
        if .4 <= opening <= 2:
            edges[count, staff, shared, sign].append((index, opening, (bar, x)))
    result = {}
    for key, matches in edges.items():
        if len(matches) != 1:
            continue
        _, staff, shared, _ = key
        index, opening, start = matches[0]
        if side == 'out' and max(rows[staff, shared]) > start:
            continue
        if side == 'in' and any(level <= start for level in levels[staff]):
            continue
        result[key] = index, opening
    return result


def _handoff(owner, count):
    """Project only an individual continuing hand. A shared gesture changes scope."""
    total, staff, shared, *rest = owner
    if total != count:
        if shared or {total, count} != {2, 3} or staff < total - 2:
            return None
        staff += count - total
    return count, staff, shared, *rest


def links(pages, accompaniment=()):
    """Map incoming page/row to the preceding row. Consumers require both projected clocks."""
    result = {}
    for p in range(1, len(pages)):
        left, right = pages[p-1], pages[p]
        outgoing = _edges(left, 'out')
        if (not outgoing or not right.get('score', {}).get('expressiveEvents')
                or not _successor(left, right)):
            continue
        for owner, (index, opening) in _edges(right, 'in').items():
            if accompaniment and accompaniment[p-1] and accompaniment[p]:
                owner = _handoff(owner, next(iter(outgoing))[0])
            if owner in outgoing:
                other, aperture = outgoing[owner]
                if abs(opening-aperture) <= .4:
                    result[p, index] = p-1, other
    return result


def join_written(pages, expressions, accompaniment=()):
    """Keep the entrance and final owned stop of one wedge per rendered part."""
    previous = links(pages, accompaniment)
    if not previous:
        return
    slots, consumed = {}, set()
    for mark in expressions:
        if not mark.get('_hairpin') or mark.get('_hairpinGeometry'):
            continue
        slots[mark['identity']] = mark
    for (p, index), (q, source) in previous.items():
        count = pages[p]['score']['dynamicChanges'][index]['staffCount']
        prior = pages[q]['score']['dynamicChanges'][source]['staffCount']
        for target in range(count):
            key = f'page:{p}/hairpin:{index}:{target}'
            start = slots.get(f'page:{q}/hairpin:{source}:{target+prior-count}')
            stop = slots.get(key)
            if start is None or stop is None or start['endTick'] > stop['startTick']:
                continue
            start.update(endTick=stop['endTick'], _hairpinEndBarStart=stop['_hairpinEndBarStart'],
                         _niente=start['_niente'] or stop['_niente'])
            slots[key] = start
            consumed.add(key)
    if consumed:
        expressions[:] = [m for m in expressions if m.get('identity') not in consumed]


def word_arrivals(pages, accompaniment=()):
    """Bind open printed words to the next owned dynamic without adding a printed wedge."""
    if len(pages) < 2 or not any(
            isinstance(e, dict) and isinstance(e.get('eventId'), str)
            and e['eventId'].startswith('lexical-dynamic:')
            for page in pages[:-1] for e in page.get('score', {}).get('expressiveEvents', ())):
        return {}
    from .hairpin_export import _lexical_caption

    nearest, arrivals = {}, {}
    for p in reversed(range(len(pages))):
        page = pages[p]
        score = page.get('score', {})
        if p + 1 < len(pages) and nearest and not _successor(page, pages[p+1]):
            nearest.clear()
        rows = defaultdict(list)
        for i, row in enumerate(score.get('dynamicChanges', ())):
            if not isinstance(row, dict):
                continue
            count, staff, bar = (row.get(k) for k in ('staffCount', 'staffIndex', 'measureIndex'))
            shared, x = row.get('sharedStaffs', False), position(row.get('positionInMeasure'))
            if (type(count) is int and type(staff) is int and type(shared) is bool
                    and type(bar) is int and 0 <= bar < len(page['measureBeats']) and x is not None):
                rows[count, staff, shared].append((bar, x, i))
        if not rows and not nearest:
            continue
        topology = _topology(score)
        if not topology:
            nearest.clear()
            continue
        total, staffs = topology
        if nearest and accompaniment and accompaniment[p] and accompaniment[p+1]:
            nearest = {mapped: index for key, index in nearest.items()
                       if (mapped := _handoff(key, total)) is not None}
        for owner in rows.keys() | nearest.keys():
            count, staff, shared = owner
            if count != total or staff not in staffs or shared and staff+1 not in staffs:
                nearest.pop(owner, None)
                continue
            if owner in rows:
                changes = rows[owner]
                bar, x, i = max(changes)
                row = score['dynamicChanges'][i]
                sign = row.get('direction')
                if (owner in nearest and sign in (-1, 1) and row.get('fixedTarget', False) is False
                        and row.get('endMeasureIndex') == len(page['measureBeats'])-1
                        and position(row.get('endPosition')) == 1
                        and sum((m, a) == (bar, x) for m, a, _ in changes) == 1
                        and _lexical_caption(score, bar, x, staff, count, sign)):
                    arrivals[nearest[owner]] = p, i
                first, at, index = min(changes)
                if sum((m, a) == (first, at) for m, a, _ in changes) == 1:
                    nearest[owner] = p, index
                else:
                    nearest.pop(owner, None)
            # A private level in either hand cannot settle an earlier shared gesture.
            if shared and ((count, staff, False) in rows or (count, staff+1, False) in rows):
                nearest.pop(owner, None)
    return arrivals
