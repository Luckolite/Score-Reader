# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Export admitted wedges using owned written clocks and explicit bar boundaries."""
import re
import struct

from .technique_export import position
from .typed_events import MAX_PACKED_STAFF_COUNT


def _lexical_caption(score, measure, pos, staff, count, direction):
    event = _lexical_event(score, measure, pos, staff, count, direction)
    return event['qualifierText'].strip() if event else None


def _lexical_event(score, measure, pos, staff, count, direction):
    field = struct.unpack('>i', struct.pack('>f', pos))[0]
    identity = f'lexical-dynamic:{measure}:{field}:{staff}:{count}:{direction}'
    kind = 'CRESCENDO' if direction > 0 else 'DIMINUENDO'
    permitted = (('crescendo', 'cresc') if direction > 0
                 else ('diminuendo', 'dimin', 'dim', 'decrescendo', 'decresc'))

    def valid(text):
        if not isinstance(text, str):
            return False
        value = text.lower()
        token = value[:-1] if value.endswith(('.', ',', ':', ';')) else value
        if token in permitted:
            return True
        qualified = re.fullmatch(r'([a-z]+)(?:\.\s*|\s+)(?:un\s+poco|poco\s+a\s+poco)\.?', value)
        return qualified is not None and qualified[1] in permitted

    for event in score.get('expressiveEvents', ()):
        if (event.get('eventId') != identity or event.get('kind') != kind
                or event.get('staffIndex') != staff or event.get('staffCount') != count
                or event.get('scope') != 'UNRESOLVED'
                or any(event.get(k) is not None for k in ('start', 'end', 'targetEventId'))
                or not valid(event.get('qualifierText'))):
            continue
        if any(row.get('sourceId') == 'dynamic-word-ocr' and row.get('staffIndex') == staff
               and row.get('staffCount') == count and valid(row.get('printedText'))
               for row in event.get('evidence', ())):
            return event
    return None


def _niente_tip(score, measure, pos, staff, count, direction):
    field = struct.unpack('>i', struct.pack('>f', pos))[0]
    source = 'printed-hairpin-niente'
    identity = f'{source}:lexical-dynamic:{measure}:{field}:{staff}:{count}:{direction}'
    kind = 'CRESCENDO' if direction > 0 else 'DIMINUENDO'
    return any(
        re.sub(r'^page:[0-9]+/', '', event.get('eventId', '')) == identity
        and event.get('kind') == kind and event.get('scope') == 'UNRESOLVED'
        and event.get('staffIndex') == staff and event.get('staffCount') == count
        and any(e.get('sourceId') == source and e.get('staffIndex') == staff
                and e.get('staffCount') == count for e in event.get('evidence', ()))
        for event in score.get('expressiveEvents', ())
    )


def _printed_alternatives(score):
    source = 'printed-alternative-hairpin'
    groups = {}
    for event in score.get('expressiveEvents', []):
        kind = event.get('kind')
        if (kind not in ('CRESCENDO', 'DIMINUENDO') or event.get('scope') != 'UNRESOLVED'
                or event.get('staffIndex') != 0 or event.get('staffCount') != 1
                or any(event.get(key) is not None for key in ('start', 'end', 'targetEventId'))
                or not any(e.get('sourceId') == source for e in event.get('evidence', []))):
            continue
        text = event.get('qualifierText')
        if not isinstance(text, str):
            continue
        try:
            measure, first, last, row, depth = text.split(':')
            measure, row = int(measure), int(row)
            first, last, depth = position(float(first)), position(float(last)), float(depth)
        except (ValueError, OverflowError):
            continue
        if (measure < 0 or row not in (0, 1) or first is None or last is None
                or first >= last or not .8 <= depth <= 7):
            continue
        groups.setdefault((measure, first, last), []).append((row, kind, depth))
    for key, group in groups.items():
        if len(group) != 2:
            continue
        upper, lower = sorted(group)
        if upper[0] == 0 and lower[0] == 1 and upper[1] != lower[1] and 1.5 <= lower[2] - upper[2] <= 3:
            yield key, (upper, lower)


def plan(page, rendered, bars, page_identity, *, single_shared_direction=False):
    score = page.get('score', {})
    notes = score.get('notes', [])
    events = page.get('events', [])
    if len(notes) != len(events) or len(rendered) != len(notes):
        return []

    def scoped(note, measure, staff, count, shared):
        return (note.get('measureIndex') == measure
                and (note.get('staffCount') == count if shared else note.get('staffIndex') == staff))

    def clock(i, measure, count):
        note, event, row = notes[i], events[i], rendered[i]
        if (any(type(note.get(k)) is not int for k in ('measureIndex', 'staffIndex', 'staffCount'))
                or note['staffCount'] != count or not 0 <= note['staffIndex'] < count
                or type(event.get('sourceNoteIndex')) is not int or event['sourceNoteIndex'] != i
                or event.get('durationFallback') is not False
                or any(type(event.get(k)) is not int or event[k] != note[k]
                       for k in ('measureIndex', 'staffIndex', 'staffCount'))
                or row.get('grace', False)
                or type(row.get('start')) is not int or type(row.get('end')) is not int
                or not bars[measure]['start'] <= row['start'] < bars[measure]['start'] + bars[measure]['length']
                or row['end'] <= row['start']):
            return None
        return row['start'], row['end']

    def column(measure, p, staff, count, shared):
        owners = [i for i, n in enumerate(notes) if scoped(n, measure, staff, count, shared)
                  and position(n.get('positionInMeasure')) == p]
        if not owners:
            return 'unowned', None
        clocks = [clock(i, measure, count) for i in owners]
        if any(c is None for c in clocks) or len({c[0] for c in clocks}) != 1:
            return 'invalid', None
        return 'exact', clocks[0][0]

    def whole_hold(measure, p, staff, count, shared):
        owners = [i for i, n in enumerate(notes) if scoped(n, measure, staff, count, shared)
                  and n.get('staffCount') == count]
        if not owners:
            return None
        for i in owners:
            n = notes[i]
            x = position(n.get('positionInMeasure'))
            c = clock(i, measure, count)
            if (x is None or x <= p or n.get('leadingRestBeats', 0) != 0
                    or n.get('followingRestBeats', 0) != 0 or c != (
                        bars[measure]['start'], bars[measure]['start'] + bars[measure]['length'])):
                return None
        return bars[measure]['start']

    def opening_attack(measure, start_pos, end_pos, staff, count, shared):
        local = [n for n in notes if scoped(n, measure, staff, count, shared)
                 and n.get('staffCount') == count]
        positions = [position(n.get('positionInMeasure')) for n in local]
        if not positions or None in positions:
            return None
        first = min(positions)
        if not start_pos < first < end_pos or first - start_pos > .12:
            return None
        if any(n.get('leadingRestBeats', 0) for n, x in zip(local, positions) if x == first):
            return None
        status, start = column(measure, first, staff, count, shared)
        return start if status == 'exact' and start == bars[measure]['start'] else None

    def short_opening_width(measure, start_pos, end_pos, staff, count, shared):
        if start_pos > .13 or end_pos > .23 or not .02 <= end_pos - start_pos <= .12:
            return None
        positions = sorted({p for i, n in enumerate(notes)
                            if scoped(n, measure, staff, count, shared)
                            and n.get('staffCount') == count and not rendered[i].get('grace', False)
                            and (p := position(n.get('positionInMeasure'))) is not None})
        if not positions or start_pos >= positions[0] or abs(end_pos - positions[0]) > .006:
            return None
        bar = bars[measure]
        status, attack = column(measure, positions[0], staff, count, shared)
        if status != 'exact' or attack != bar['start']:
            return None
        width = (end_pos - start_pos) * bar['length']
        second = next((p for p in positions if p - positions[0] > .006), None)
        if second is not None:
            status, later = column(measure, second, staff, count, shared)
            if status == 'exact' and width * .72 <= later - attack <= width * 1.45:
                return later
        return attack + max(1, int(width + .5))

    result, seen = [], set()
    upper_words, lower_words = set(), {}
    for index, change in enumerate(score.get('dynamicChanges', [])):
        m, end, staff, count = (change.get(k) for k in
                               ('measureIndex', 'endMeasureIndex', 'staffIndex', 'staffCount'))
        start_pos, end_pos = position(change.get('positionInMeasure')), position(change.get('endPosition'))
        direction = change.get('direction')
        shared = change.get('sharedStaffs', False)
        timing = change.get('sharedTiming', shared)
        if (type(direction) is not int or direction not in (-1, 1)
                or type(m) is not int or type(end) is not int or not 0 <= m <= end < len(bars)
                or type(staff) is not int or type(count) is not int or not 0 <= staff < count <= MAX_PACKED_STAFF_COUNT
                or start_pos is None or end_pos is None
                or type(shared) is not bool or type(timing) is not bool):
            continue
        timing |= shared
        start_status, start = column(m, start_pos, staff, count, timing)
        if start_status == 'invalid':
            continue
        if start_status == 'unowned':
            start = whole_hold(m, start_pos, staff, count, timing)
            if start is None:
                start = bars[m]['start'] + int(bars[m]['length'] * start_pos + .5)
        if end_pos in (0, 1):
            stop = bars[end]['start'] + int(bars[end]['length'] * end_pos)
        else:
            status, stop = column(end, end_pos, staff, count, timing)
            if status == 'invalid':
                continue
            if status == 'unowned':
                stop = bars[end]['start'] + int(bars[end]['length'] * end_pos + .5)
        word = _lexical_event(score, m, start_pos, staff, count, direction)
        lexical = word['qualifierText'].strip() if word else None
        niente = _niente_tip(score, m, start_pos, staff, count, direction)
        if stop <= start and m == end and end_pos not in (0, 1):
            later = short_opening_width(m, start_pos, end_pos, staff, count, timing)
            if later is not None:
                start, stop = bars[m]['start'], later
        if stop <= start and start_status == 'unowned' and m == end and end_pos not in (0, 1):
            # With a proved opening chord, use its written clock if literal page spacing
            # would reverse an otherwise forward, exactly owned wedge.
            recovered = opening_attack(m, start_pos, end_pos, staff, count, timing)
            if recovered is not None:
                start = recovered
        if stop <= start and lexical is None:
            continue
        # Words are an independent printed direction even if no playable ramp has length.
        if stop <= start:
            stop = None
        targets = sorted({n['staffIndex'] for n in notes
                          if type(n.get('staffIndex')) is int and 0 <= n['staffIndex'] < count
                          and type(n.get('staffCount')) is int and n['staffCount'] == count}) if shared else [staff]
        physical_shared = single_shared_direction and shared and count == 2
        if physical_shared:
            targets = targets[:1]
        for target in targets:
            key = (m, end, target, count, direction, start, stop, physical_shared)
            if key in seen:
                continue
            seen.add(key)
            # Two playback lanes can name one printed keyboard direction. Do not
            # collapse independent words, even when text and horizontal position match.
            if word and count > 2 and not shared and len(word['evidence']) == 2:
                ink, pair = word['evidence']
                if (pair.get('sourceId') == 'dynamic-word-pair' and pair.get('staffCount') == count
                        and type(pair.get('staffIndex')) is int and type(pair.get('pageIndex')) is int
                        and type(pair.get('visualX')) in (int, float) and 0 <= pair['visualX'] <= 1
                        and pair['pageIndex'] == ink.get('pageIndex') and pair['visualX'] == ink.get('visualX')
                        and pair.get('printedText') == ink.get('printedText') == word['qualifierText']):
                    source = (m, start_pos, direction, count, pair['staffIndex'],
                              pair['pageIndex'], pair['visualX'], pair['printedText'])
                    if staff == pair['staffIndex']:
                        upper_words.add(source)
                    elif staff == pair['staffIndex'] + 1:
                        lower_words[len(result)] = source
            result.append(dict(identity=f'{page_identity}/hairpin:{index}:{target}',
                kind='CRESCENDO' if direction == 1 else 'DIMINUENDO', scope='PART',
                staffIndex=target, staffCount=count, startTick=start, endTick=stop,
                ownerIds=[], evidence=[], _lexicalHairpin=lexical, _niente=niente,
                _hairpin=None if lexical else ('crescendo' if direction == 1 else 'diminuendo'),
                _hairpinStartBarStart=bars[m]['start'], _hairpinEndBarStart=bars[end]['start']))
    if lower_words:
        result = [row for i, row in enumerate(result) if lower_words.get(i) not in upper_words]
    for (measure, first, last), pair in _printed_alternatives(page.get('score', {})):
        if measure >= len(bars):
            continue
        start_status, start = column(measure, first, 0, 1, False)
        end_status, stop = column(measure, last, 0, 1, False)
        if start_status != 'exact' or end_status != 'exact' or stop <= start:
            continue
        bar_start = bars[measure]['start']
        for row, kind, depth in pair:
            result.append(dict(identity=f'{page_identity}/alternative-hairpin:{measure}:{row}',
                kind=kind, scope='PART', staffIndex=0, staffCount=1, startTick=start, endTick=stop,
                ownerIds=[], evidence=[], _hairpin='crescendo' if kind == 'CRESCENDO' else 'diminuendo',
                _hairpinStartBarStart=bar_start, _hairpinEndBarStart=bar_start,
                _hairpinGeometry={'default-y': str(round(-10 * (4 + depth), 3))}))
    return result
