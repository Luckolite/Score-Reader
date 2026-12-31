# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Resolve written voice owners from terminal chords and parallel rest evidence."""
from bisect import bisect_right
from collections import defaultdict
from itertools import accumulate
import math

from .musicxml_notation import DIVISIONS, ticks
from .rest_kinds import rest_kind


def accompanied_melody(page, source_notes, clocks, measure_starts):
    """A continuous lower part under a held or resting upper part stays in voice two."""
    candidates = {n.get('measureIndex') for n in source_notes
                  if isinstance(n, dict) and n.get('staffCount') == 1 and n.get('stemDirection') == 1
                  and type(n.get('measureIndex')) is int}
    if not candidates:
        return {}
    rows = defaultdict(list)
    rests = defaultdict(int)
    columns = defaultdict(list)
    for r in page.get('score', {}).get('rests', []):
        m = r.get('measureIndex')
        if type(m) is not int or m not in candidates:
            continue
        duration = r.get('durationBeats')
        if (r.get('staffCount') != 1 or r.get('kind', 'LITERAL') != 'LITERAL'
                or type(duration) not in (int, float) or not 0 <= m < len(measure_starts) - 1
                or not 0 < duration <= measure_starts[m+1] - measure_starts[m] + 1e-6):
            candidates.discard(m)
        else:
            rests[m] += ticks(duration)
            columns[m].append(r)
    for i, e in enumerate(page['events']):
        m = e.get('measureIndex')
        if type(m) is int and 0 <= m < len(measure_starts) - 1:
            if m in candidates:
                rows[m].append(i)
            if e.get('tiedFromPrevious') and clocks[i][0] == ticks(measure_starts[m]):
                candidates.discard(m - 1)
    result = {}
    for m, indices in rows.items():
        if m not in candidates or len(indices) < 4:
            continue
        start, end = ticks(measure_starts[m]), ticks(measure_starts[m + 1])
        upper, lower = {}, {}
        sides = {}
        neutral = None
        for i in indices:
            e = page['events'][i]
            owner = e.get('sourceNoteIndex')
            if type(owner) is not int or not 0 <= owner < len(source_notes):
                break
            n = source_notes[owner]
            if not isinstance(n, dict):
                break
            t, length, grace = clocks[i]
            stem = n.get('stemDirection')
            if stem == 0 and neutral is None and n.get('beamCount') == 1 and length * 2 == DIVISIONS:
                neutral = t
                stem = -1
            if (stem not in (-1, 1) or n.get('staffCount') != 1 or e.get('staffCount') != 1
                    or n.get('measureIndex') != m or n.get('crossStaffBeam') or grace or e.get('durationFallback')
                    or n.get('kind', 'PITCHED') != 'PITCHED' or n.get('visualSize', 'FULL') != 'FULL'
                    or e.get('tiedFromPrevious') or n.get('tiedFromPrevious') or n.get('boundaryTies')
                    or n.get('tupletDivisor', 1) != 1 or n.get('octaveShift') or length <= 0 or t < start or t+length > end):
                break
            lane = upper if stem > 0 else lower
            if lane.setdefault(t, t+length) != t+length:
                break
            sides[i] = -stem
        else:
            if len(columns[m]) == 2 and upper and lower and (neutral is None or neutral == start):
                lane = [dict(page['events'][i], start=clocks[i][0], end=clocks[i][0]+clocks[i][1])
                        for i in indices]
                if _exchanged_rests(columns[m], lane, source_notes, start, end):
                    result.update((i, -1 if clocks[i][0] == start else sides[i]) for i in indices)
                    continue
            # Equal durations would merge an inset lower line into the running
            # upper chords. Require visible rests on both sides of the inset.
            if (neutral is None and rests[m] and len(lower) >= 2 and upper
                    and min(lower) > start and max(lower.values()) < end
                    and all(upper.get(t) == release for t, release in lower.items())):
                lane = [dict(page['events'][i], start=clocks[i][0], end=clocks[i][0]+clocks[i][1],
                             voice=sides[i]) for i in indices]
                spans = paired_rest_spans(columns[m], lane, source_notes, start, end)
                if spans and spans[0][0] == start and spans[-1][1] == end:
                    result.update(sides)
                continue
            if not upper or len(lower) < 3:
                continue
            # An upper voice may re-enter over a held closing bass note. The
            # printed rest must fill the entire gap before that final attack.
            returning = (neutral is None and len(columns[m]) == 1 and len(upper) == 2
                         and upper.get(start) == max(lower) and upper[max(upper)] == end
                         and max(lower) + rests[m] == max(upper))
            if not returning and not upper.keys() <= lower.keys():
                continue
            if not rests[m] and not any(upper[t] > lower[t] for t in upper):
                continue
            # A lone obscured shaft is eligible only inside a continuous eighth-note run.
            if neutral is not None:
                half = DIVISIONS // 2
                if neutral in upper or lower.get(neutral-half) != neutral or lower.get(neutral+half) != neutral+2*half:
                    continue
            order = sorted(lower)
            if [lower[t] for t in order] != order[1:] + [end] or order[0] != start:
                continue
            cursor = min(upper)
            silence = 0
            for t in sorted(upper):
                if t < cursor:
                    break
                silence += t - cursor
                cursor = upper[t]
            else:
                if silence + end - cursor == rests[m]:
                    result.update(sides)
    return result


def _exchanged_rests(rows, events, notes, start, end):
    """Two rests in opposite registers each align with an attack of the other line."""
    if len(rows) != 2 or not all(type(r.get('positionInMeasure')) in (int, float) for r in rows):
        return []
    upper, lower = {}, {}
    heads = defaultdict(list)
    voices = {}
    for e in events:
        n = notes[e['sourceNoteIndex']]
        t, release = e['start'], e['end']
        stem = n.get('stemDirection')
        if stem == 0 and t == start and n.get('beamCount') == 1 and release - t == DIVISIONS // 2:
            stem = 1
        if stem not in (-1, 1):
            return []
        if 'voice' in e and voices.setdefault(stem, e['voice']) != e['voice']:
            return []
        lane = upper if stem > 0 else lower
        if lane.setdefault(t, release) != release:
            return []
        heads[t, stem].append(n)
    if min(len(upper), len(lower)) < 2 or min(upper) != start or min(lower) != max(upper):
        return []
    join = min(lower)
    for lane in (upper, lower):
        order = sorted(lane)
        if any(lane[t] != u for t, u in zip(order, order[1:])):
            return []
    tail = upper[join]
    if lower[max(lower)] != end or tail not in lower or tail <= join:
        return []
    first, last = sorted(rows, key=lambda r: r['positionInMeasure'])
    if not first['positionInMeasure'] < last['positionInMeasure']:
        return []
    lead = join - ticks(first['durationBeats'])
    if not (start < lead < join and lead in upper and tail + ticks(last['durationBeats']) == end):
        return []
    for row, anchor, stem in ((first, lead, 1), (last, tail, -1)):
        x, y, h = (row.get(key) for key in ('positionInMeasure', 'pageY', 'pageHeight'))
        if not all(type(v) in (int, float) and 0 < v < 1 for v in (x, y, h)):
            return []
        peers = heads[anchor, stem]
        if any(n.get('stemDirection') != stem or type(n.get('pageY')) not in (int, float)
               or not 0 < n['pageY'] < 1 or (y - n['pageY']) * stem < .5 * h
               or type(n.get('positionInMeasure')) not in (int, float)
               or not abs(n['positionInMeasure'] - x) <= .018 for n in peers):
            return []
    return [(lead, join), (tail, end)]


def paired_rest_spans(rows, present, notes, start, end):
    """Show printed rests filling gaps in just one of two simultaneous lines."""
    if not rows or len({n['voice'] for n in present}) != 2:
        return []
    marks = {}
    for r in rows:
        x, duration = r.get('positionInMeasure'), r.get('durationBeats')
        if (r.get('staffCount') != 1 or r.get('kind', 'LITERAL') != 'LITERAL'
                or type(x) not in (int, float) or not 0 < x < 1 or x in marks
                or type(duration) not in (int, float) or not 0 < duration <= (end-start)/DIVISIONS):
            return []
        marks[x] = ticks(duration)
        if not marks[x]:
            return []
    lanes = defaultdict(set)
    for n in present:
        i = n.get('sourceNoteIndex')
        if (type(i) is not int or not 0 <= i < len(notes) or n.get('staffCount') != 1
                or n.get('measureIndex') != rows[0]['measureIndex'] or n.get('grace')
                or n.get('durationFallback') or n['start'] < start or n['end'] > end
                or n['start'] >= n['end'] or n.get('retainedTremolo')):
            return []
        owner = notes[i]
        x = owner.get('positionInMeasure')
        if (owner.get('staffCount') != 1 or owner.get('measureIndex') != n['measureIndex']
                or owner.get('crossStaffBeam') or owner.get('tupletDivisor', 1) != 1
                or type(x) not in (int, float) or not 0 <= x <= 1):
            return []
        lanes[n['voice']].add((n['start'], n['end'], x))
    gaps = []
    for lane in lanes.values():
        cursor, left = start, 0
        prior = None
        spans = []
        for t, release, x in sorted(lane):
            if prior == (t, release):
                left = max(left, x)
                continue
            if t < cursor or x < left:
                return []
            if t > cursor:
                spans.append((cursor, t, left, x))
            cursor, left, prior = release, x, (t, release)
        if cursor < end:
            spans.append((cursor, end, left, 1))
        if spans:
            if gaps:
                return _exchanged_rests(rows, present, notes, start, end)
            gaps = spans
    result = []
    columns = sorted(marks, reverse=True)
    for t, release, left, right in gaps:
        if not columns or columns[-1] >= right:
            continue
        while columns and columns[-1] < right:
            x = columns.pop()
            if x <= left or t + marks[x] > release:
                return []
            result.append((t, t + marks[x]))
            t += marks[x]
        if t != release:
            return []
    return [] if columns else result


def complete_stem_order(groups, beamed_owners, bar_starts, bar_ends, tie_sources):
    """Keep a pair of complete lines stable when the faster voice changes."""
    if len(bar_starts) < 2 or len(groups) < 4:
        return {}
    # Ordinary one-line scores cannot qualify; avoid sorting their attacks.
    starts = set(bar_starts)
    up = {key[0] for key, chord in groups.items()
          if key[0] in starts and chord[0]['retainedStemDirection'] == 1}
    if len(up) < 2 or not any(key[0] in up and chord[0]['retainedStemDirection'] == -1
                              for key, chord in groups.items()):
        return {}
    by_bar = defaultdict(list)
    for (start, end, octave, side, rest, pair), chord in groups.items():
        bar = bisect_right(bar_starts, start) - 1
        if bar < 0 or end > bar_ends[bar]:
            return {}  # A spanning note can already occupy a lane in the next bar.
        by_bar[bar].append((start, end, octave or side or rest or pair, chord))

    closed = {}
    for bar, spans in by_bar.items():
        if len(spans) < 3:
            continue
        cursors = {1: bar_starts[bar], -1: bar_starts[bar]}
        order = {}
        source = None
        for start, end, reserved, chord in sorted(spans, key=lambda item: item[0]):
            first = chord[0]
            stem = first['retainedStemDirection']
            if reserved or stem not in cursors or cursors[stem] != start:
                break
            if source is None:
                source = first.get('staffCount'), first['_sourceSection']
            if any(n['retainedStemDirection'] != stem or n['sharedVoiceOrder']
                   or n['retainedVisualSize'] != 'FULL' or n.get('durationFallback')
                   or n.get('kind', 'PITCHED') != 'PITCHED' or n['sourceIdentity'] in beamed_owners
                   or (n.get('staffCount'), n['_sourceSection']) != source
                   or tie_sources.get(n['sourceIdentity'], n)['retainedStemDirection'] != stem
                   for n in chord):
                break
            order[first['sourceIdentity']] = -stem
            cursors[stem] = end
        else:
            if cursors[1] == cursors[-1] == bar_ends[bar]:
                closed[bar] = source, order

    # Never change just one end of a tie into an unproved neighboring bar.
    result = {}
    bar = 0
    while bar < len(bar_starts):
        if bar not in closed:
            bar += 1
            continue
        first = bar
        while bar+1 in closed and closed[bar+1][0] == closed[first][0]:
            bar += 1
        if (bar > first
                and not any(n['tie_stop'] for start, _, _, chord in by_bar[first]
                            if start == bar_starts[first] for n in chord)
                and not any(n['tie_start'] for _, end, _, chord in by_bar[bar]
                            if end == bar_ends[bar] for n in chord)):
            for i in range(first, bar+1):
                result.update(closed[i][1])
        bar += 1
    return result


def opposed_beamed_voices(page, source_notes, clocks, groups, measure_starts=None):
    """Separate aligned grand-staff parts or independently beamed stems."""
    singles, chords, dyads = set(), set(), set()
    for columns, bridges, _ in groups:
        # A printed dyad stays together even when a third, separately flagged
        # note starts on its outer stem. Require the entire repeated-dyad rail.
        if (len(columns) >= 3 and all(len(c) == 2 for c in columns)
                and all(mask & 1 for mask in bridges)):
            dyads.update((frozenset(columns[0]), frozenset(columns[-1])))
        for column in columns:
            if len(column) > 1:
                chords.update(column)
        for left, right, mask in zip(columns, columns[1:], bridges):
            if left and right and mask & 1:
                singles.update(left + right)
    singles.difference_update(chords)
    attacks = defaultdict(list)
    # Leave both ends of a tie to the continuity rules, even with partial ownership.
    tied = set()
    for i, event in enumerate(page['events']):
        start, duration, grace = clocks[i]
        lane = tuple(event.get(k) for k in ('measureIndex', 'staffIndex', 'staffCount'))
        if not grace and duration > 0 and all(type(k) is int for k in lane):
            attacks[lane, start, duration].append(i)
            owner = event.get('sourceNoteIndex')
            if event.get('tiedFromPrevious') or (type(owner) is int and 0 <= owner < len(source_notes)
                                                 and source_notes[owner].get('tiedFromPrevious')):
                tied.add((lane[1], start))
    sides = {}
    for (lane, start, duration), pair in attacks.items():
        endpoint = (lane[2] == 1 and len(pair) == 3 and dyads and (lane[1], start) not in tied
                    and (lane[1], start + duration) not in tied and singles.isdisjoint(pair)
                    and chords.intersection(pair) in dyads)
        if len(pair) < 2 or not endpoint and not chords.isdisjoint(pair):
            continue
        aligned = (lane[2] == 2 and len(pair) <= 8 and (lane[1], start) not in tied
                   and (lane[1], start + duration) not in tied)
        beamed = endpoint or not singles.isdisjoint(pair)
        closing = (len(pair) == 2 and _compound_closing_eighth(page, measure_starts, lane, start, duration)
                   and (lane[1], start) not in tied and (lane[1], start + duration) not in tied)
        aligned |= closing
        if not aligned and not beamed:
            continue
        heads = {1: [], -1: []}
        for i in pair:
            owner = page['events'][i].get('sourceNoteIndex')
            if type(owner) is not int or not 0 <= owner < len(source_notes):
                break
            note = source_notes[owner]
            x, y = note.get('positionInMeasure'), note.get('pageY')
            stem = note.get('stemDirection')
            if (type(stem) is not int or abs(stem) != 1 or type(note.get('staffStep')) is not int
                    or (note.get('measureIndex'), note.get('staffIndex'), note.get('staffCount')) != lane
                    or note.get('kind', 'PITCHED') != 'PITCHED' or note.get('crossStaffBeam')
                    or note.get('visualSize', 'FULL') != 'FULL'
                    or note.get('articulations', 0) & (1 << 15 | 7 << 16)
                    or type(x) not in (float, int) or type(y) not in (float, int)
                    or not (0 <= x <= 1 and 0 < y <= 1)):
                break
            aligned &= note.get('tupletDivisor', 1) == 1 and not note.get('octaveShift')
            aligned &= not closing or (note.get('beamCount') == 1 and not note.get('augmentationDots')
                                        and not note.get('boundaryTies') and not note.get('tiedFromPrevious'))
            if endpoint and (note.get('tupletDivisor', 1) != 1 or note.get('augmentationDots')
                             or note.get('boundaryTies') or page['events'][i].get('durationFallback')):
                break
            beamed &= note.get('beamCount') in (1, 2)
            heads[stem].append((i, x, y, note['staffStep']))
        else:
            upper, lower = heads[1], heads[-1]
            aligned &= len({h[3] for h in upper + lower}) == len(pair)
            if endpoint:
                beamed &= any(len(row) == 2 and frozenset(h[0] for h in row) in dyads for row in (upper, lower))
            else:
                beamed &= any(len(row) == 1 and row[0][0] in singles for row in (upper, lower))
            if not (aligned or beamed):
                continue
            xs = [x for _, x, _, _ in upper + lower]
            tolerance = .004 if closing else .035 if aligned else .01
            if (upper and lower and max(xs) - min(xs) <= tolerance
                    and max(a[2] for a in upper) < min(b[2] for b in lower)
                    and min(a[3] for a in upper) > max(b[3] for b in lower)):
                for stem, row in heads.items():
                    for i, *_ in row:
                        sides[i] = -stem
    return sides


def _compound_closing_eighth(page, starts, lane, start, duration):
    measure, staff, count = lane
    if (starts is None or count < 3 or not 0 <= measure < len(starts) - 1
            or duration != ticks(.5) or start + duration != ticks(starts[measure + 1])
            or ticks(starts[measure + 1] - starts[measure]) != ticks(3)):
        return False
    score = page.get('score', {})
    meter = None
    for change in score.get('meterChanges', ()):
        if change.get('measureIndex', -1) <= measure:
            meter = (change.get('numerator'), change.get('denominator'))
    return meter == (6, 8) and any(
        r.get('measureIndex') == measure and r.get('staffIndex') == staff and r.get('staffCount') == count
        and r.get('durationBeats') == .5 and .55 <= r.get('positionInMeasure', -1) <= .8
        for r in score.get('rests', ())
    )


def opposed_unisons(page, source_notes, clocks):
    """Separate two printed voices at one head without assigning nearby chords."""
    heads = defaultdict(list)
    for i, event in enumerate(page['events']):
        owner = event.get('sourceNoteIndex')
        if type(owner) is not int or not 0 <= owner < len(source_notes):
            continue
        note = source_notes[owner]
        start, duration, grace = clocks[i]
        stem = note.get('stemDirection')
        x, y = note.get('positionInMeasure'), note.get('pageY')
        lane = tuple(event.get(key) for key in ('measureIndex', 'staffIndex', 'staffCount'))
        if (grace or duration <= 0 or type(stem) is not int or abs(stem) != 1
                or not all(type(v) is int for v in lane)
                or lane != (note.get('measureIndex'), note.get('staffIndex'), note.get('staffCount'))
                or type(event.get('midi')) is not int or type(note.get('staffStep')) is not int
                or note.get('kind', 'PITCHED') != 'PITCHED' or note.get('crossStaffBeam')
                or type(x) not in (float, int) or type(y) not in (float, int)
                or not (0 <= x <= 1 and 0 < y <= 1)):
            continue
        key = lane, start, duration, x, y, note['staffStep'], event['midi']
        heads[key].append((i, owner, stem))
    sides = {}
    for pair in heads.values():
        if len(pair) != 2:
            continue
        (i, a, first), (j, b, second) = pair
        if a != b and first == -second:
            sides[i], sides[j] = -first, -second
    return sides


def shared_head_voices(page, source_notes, clocks, measure_starts):
    """Keep complete opposing parts separate through a common printed head."""
    lanes = defaultdict(list)
    for i, event in enumerate(page['events']):
        key = event.get('measureIndex'), event.get('staffIndex'), event.get('staffCount')
        if all(type(v) is int for v in key):
            lanes[key].append(i)
    result = {}
    for (bar, staff, count), indices in lanes.items():
        if not 0 <= bar < len(measure_starts) - 1 or len(indices) < 4:
            continue
        attacks = {1: {}, -1: {}}
        triplets = 0
        owners, heads, sides = set(), defaultdict(list), {}
        for i in indices:
            event = page['events'][i]
            owner = event.get('sourceNoteIndex')
            if type(owner) is not int or not 0 <= owner < len(source_notes) or owner in owners:
                break
            owners.add(owner)
            note = source_notes[owner]
            start, duration, grace = clocks[i]
            stem = note.get('stemDirection')
            x, y = note.get('positionInMeasure'), note.get('pageY')
            if (grace or duration <= 0 or type(stem) is not int or stem not in attacks
                    or (note.get('measureIndex'), note.get('staffIndex'), note.get('staffCount')) != (bar, staff, count)
                    or note.get('kind', 'PITCHED') != 'PITCHED' or type(event.get('midi')) is not int
                    or type(x) not in (float, int) or type(y) not in (float, int) or not (0 <= x <= 1 and 0 < y <= 1)
                    or note.get('visualSize', 'FULL') != 'FULL'
                    or event.get('tiedFromPrevious') or note.get('articulations', 0) & (1 << 15 | 7 << 16)
                    or any(note.get(k) for k in ('crossStaffBeam', 'octaveShift', 'tiedFromPrevious'))
                    or attacks[stem].setdefault(start, duration) != duration):
                break
            if note.get('tupletDivisor', 1) != 1:
                if (note.get('tupletDivisor') != 3 or note.get('tupletNormalNotes') != 2
                        or note.get('beamCount') != 1 or duration != ticks(1 / 3)):
                    break
                triplets += 1
            heads[start, duration, x, y, event['midi']].append(stem)
            sides[i] = -stem
        else:
            if not any(sorted(pair) == [-1, 1] for pair in heads.values()):
                continue
            # A single shared pitch is insufficient to split neighboring chords.
            # Each stem direction must independently account for the whole bar.
            def complete(row):
                cursor = ticks(measure_starts[bar])
                if len(row) < 2:
                    return False
                for at in sorted(row):
                    if at != cursor:
                        return False
                    cursor += row[at]
                return cursor == ticks(measure_starts[bar + 1])

            if triplets:
                # Two or more consecutive groups with opposing stems may enter after a single voice.
                if triplets != len(indices) or not complete(attacks[-1]):
                    continue
                paired = sorted(at for (at, _, _, _, _), stems in heads.items() if sorted(stems) == [-1, 1])
                if (len(paired) >= 6 and len(paired) % 3 == 0 and len(paired) == len(attacks[1])
                        and len(indices) == len(paired) + len(attacks[-1])
                        and all(b - a == ticks(1 / 3) for a, b in zip(paired, paired[1:]))):
                    result.update(sides)
            elif all(complete(row) for row in attacks.values()):
                result.update(sides)
    return result


def repeated_opposed_quarters(page, source_notes, clocks):
    """Keep repeated simultaneous up- and downstem chords on separate voices."""
    columns = defaultdict(lambda: defaultdict(list))
    for i, event in enumerate(page['events']):
        if event.get('staffCount') != 2 or event.get('staffIndex') != 1:
            continue
        owner = event.get('sourceNoteIndex')
        if type(owner) is not int or not 0 <= owner < len(source_notes):
            return {}
        n = source_notes[owner]
        bar = event.get('measureIndex')
        if (type(bar) is not int or n.get('measureIndex') != bar
                or n.get('staffCount') != 2 or n.get('staffIndex') != 1):
            return {}
        columns[bar][clocks[i][0]].append((i, n))
    result = {}
    for bar, attacks in columns.items():
        if not 0 <= bar < len(page['measureBeats']) or page['measureBeats'][bar] != 4 or len(attacks) != 4:
            continue
        starts = sorted(attacks)
        if any(at != starts[0] + beat * DIVISIONS for beat, at in enumerate(starts)):
            continue
        sides = {}
        opposed = 0
        for at in starts:
            heads = attacks[at]
            if any(clocks[i] != (at, DIVISIONS, False)
                   or type(n.get('stemDirection')) is not int or n['stemDirection'] not in (-1, 1)
                   or type(n.get('staffStep')) is not int or type(n.get('positionInMeasure')) not in (float, int)
                   or not 0 <= n['positionInMeasure'] <= 1 or n.get('tupletDivisor', 1) != 1
                   or n.get('kind', 'PITCHED') != 'PITCHED' or n.get('visualSize', 'FULL') != 'FULL'
                   or n.get('articulations', 0) & (1 << 15 | 7 << 16)
                   or any(n.get(key) for key in ('crossStaffBeam', 'tiedFromPrevious', 'augmentationDots',
                                                   'leadingRestBeats', 'followingRestBeats', 'octaveShift'))
                   for i, n in heads):
                break
            positions = [n['positionInMeasure'] for _, n in heads]
            if max(positions) - min(positions) > .025:
                break
            up = [n['staffStep'] for _, n in heads if n['stemDirection'] == 1]
            down = [n['staffStep'] for _, n in heads if n['stemDirection'] == -1]
            if up and down:
                if min(len(up), len(down)) < 2 or min(up) <= max(down):
                    break
                opposed += 1
                sides.update((i, -n['stemDirection']) for i, n in heads)
        else:
            if opposed >= 2:
                result.update(sides)
    return result


def terminal_opposed_quarter_voices(page, source_notes, written_clocks):
    regions = page['score'].get('measures', [])
    last = len(page['measureBeats']) - 1
    if last < 0 or len(regions) != last + 1 or regions[-1].get('cadenceQuarterBeats') != 1:
        return {}
    members = [i for i, n in enumerate(page['events']) if n.get('measureIndex') == last]
    if not 2 <= len(members) <= 8:
        return {}
    voices, positions = {}, []
    onset = written_clocks[members[0]][0]
    for i in members:
        event = page['events'][i]
        owner = event.get('sourceNoteIndex', i)
        if type(owner) is not int or not 0 <= owner < len(source_notes):
            return {}
        note = source_notes[owner]
        position = note.get('positionInMeasure')
        direction = note.get('stemDirection')
        if (written_clocks[i] != (onset, DIVISIONS, False) or event.get('staffIndex') != 1
                or note.get('measureIndex') != last or note.get('staffIndex') != 1 or note.get('staffCount') != 2
                or type(direction) is not int or direction not in (-1, 1)
                or not isinstance(position, (float, int)) or not 0 <= position <= 1
                or note.get('unbeamedDurationBeats') != 1 or note.get('beamCount', 0) != 0
                or note.get('augmentationDots', 0) != 0 or note.get('tupletDivisor', 1) != 1
                or note.get('kind', 'PITCHED') != 'PITCHED' or note.get('visualSize', 'FULL') != 'FULL'
                or note.get('writtenAccidental', 2) != 2 or note.get('openStringTouch') is not None
                or note.get('articulations', 0) & (1 << 15 | 7 << 16)
                or any(note.get(key) for key in ('crossStaffBeam', 'tiedFromPrevious', 'boundaryTies',
                        'leadingRestBeats', 'followingRestBeats', 'harmonicSemitones', 'octaveShift',
                        'compactOpening'))):
            return {}
        positions.append(position)
        voices[i] = -direction
    return voices if set(voices.values()) == {-1, 1} and max(positions) - min(positions) <= .04 else {}


def parallel_lower_rest_owners(page, source_notes, written_clocks):
    # Keep the bass staff and recover the printed second voice from its closed clock.
    rests_by_bar = defaultdict(list)
    for rest in page['score'].get('rests', []):
        if rest.get('staffIndex') == 1 and rest.get('staffCount') == 2:
            rests_by_bar[rest.get('measureIndex')].append(rest)
    if not rests_by_bar or len(page['events']) != len(source_notes):
        return set()
    bar_starts = list(accumulate(page['measureBeats'], initial=0))
    lanes = defaultdict(list)
    for index, event in enumerate(page['events']):
        owner = event.get('sourceNoteIndex', index)
        if type(owner) is not int or not 0 <= owner < len(source_notes):
            return set()
        note = source_notes[owner]
        if note.get('staffIndex') == 1 and note.get('staffCount') == 2:
            lanes[note.get('measureIndex')].append((index, owner, note, event))
    owners = set()
    for bar, rests in rests_by_bar.items():
        if (type(bar) is not int or not 0 <= bar < len(page['measureBeats'])
                or page['measureBeats'][bar] != 4 or len(rests) != 1):
            continue
        rest = rests[0]
        if (rest_kind(rest) != 'LITERAL' or rest.get('durationBeats') != 2
                or not all(isinstance(rest.get(k), (int, float)) and math.isfinite(rest[k])
                           for k in ('pageHeight', 'pageY', 'positionInMeasure'))
                or rest['pageHeight'] <= 0):
            continue
        entries = lanes[bar]
        if len(entries) != len({owner for _, owner, _, _ in entries}):
            continue
        quarters, halves = [], []
        for index, _, note, event in entries:
            if (event.get('staffIndex') != 1 or event.get('staffCount') != 2
                    or event.get('measureIndex') != bar or event.get('durationFallback')
                    or note.get('kind', 'PITCHED') != 'PITCHED' or note.get('beamCount', 0) != 0
                    or note.get('augmentationDots', 0) != 0 or note.get('tupletDivisor', 1) != 1
                    or note.get('articulations', 0) & (1 << 15)
                    or not all(isinstance(note.get(k), (int, float)) and math.isfinite(note[k])
                               for k in ('pageY', 'positionInMeasure', 'staffStep'))
                    or any(note.get(k) for k in ('leadingRestBeats', 'followingRestBeats', 'crossStaffBeam'))):
                break
            duration = note.get('unbeamedDurationBeats')
            if duration == 1 and note.get('staffStep', -1) >= 7:
                quarters.append((index, note))
            elif duration == 2:
                halves.append((index, note))
            else:
                break
        else:
            low = [(i, note) for i, note in halves if note.get('staffStep', 1) <= 0]
            if len(quarters) != 2 or not 3 <= len(halves) <= 6 or len(low) != 1:
                continue
            quarters.sort(key=lambda pair: pair[1]['positionInMeasure'])
            (first_i, first), (second_i, second) = quarters
            (low_i, lower), = low
            x1, x2, x3 = (note['positionInMeasure'] for note in (first, second, lower))
            rest_y = rest['pageY']
            start = ticks(bar_starts[bar])
            if (first.get('stemDirection') != 1 or second.get('stemDirection', 0) < 0
                    or abs(x1 - rest['positionInMeasure']) > .08 or x2 - x1 < .10 or x3 - x2 < .08
                    or max(first['pageY'], second['pageY']) >= rest_y or not lower['pageY'] > rest_y
                    or written_clocks[first_i] != (start, DIVISIONS, False)
                    or written_clocks[second_i] != (start + DIVISIONS, DIVISIONS, False)):
                continue
            if all(
                abs(note['positionInMeasure'] - x3) <= .018
                and (i == low_i or (note['staffStep'] >= lower['staffStep'] + 4
                    and note['pageY'] < rest_y - rest['pageHeight'] * .5))
                and written_clocks[i] == (start + 2 * DIVISIONS, 2 * DIVISIONS, False)
                for i, note in halves
            ):
                owners.add(low_i)
    return owners


def printed_parallel_sixteenth_voices(page, source_notes, clocks, beam_groups):
    """Keep two exact sixteenth lanes when each has its own four printed double rails."""
    slots = 16
    step = DIVISIONS // 4
    quartets = {
        tuple(column[0] for column in columns)
        for columns, bridges, hooks in beam_groups
        if len(columns) == 4 and all(len(column) == 1 for column in columns)
        and bridges == [3, 3, 3] and not hooks
    }
    if not quartets:
        return {}

    by_staff = defaultdict(list)
    for i, event in enumerate(page['events']):
        key = tuple(event.get(k) for k in ('measureIndex', 'staffIndex', 'staffCount'))
        by_staff[key].append(i)
    starts = [ticks(beat) for beat in accumulate(page['measureBeats'], initial=0)]
    voices = {}
    for (measure, staff, count), lane in by_staff.items():
        if (len(lane) != 2 * slots or type(measure) is not int
                or not 0 <= measure < len(page['measureBeats']) or page['measureBeats'][measure] != 4):
            continue
        sides = {-1: {}, 1: {}}
        owners = set()
        for i in lane:
            owner = page['events'][i].get('sourceNoteIndex')
            if type(owner) is not int or not 0 <= owner < len(source_notes) or owner in owners:
                break
            owners.add(owner)
            note = source_notes[owner]
            direction = note.get('stemDirection')
            start, duration, grace = clocks[i]
            offset = start - starts[measure]
            if (grace or not 0 <= offset < slots * step or offset % step or duration != step
                    or direction not in sides or offset in sides[direction]
                    or (note.get('measureIndex'), note.get('staffIndex'), note.get('staffCount')) != (measure, staff, count)
                    or note.get('kind', 'PITCHED') != 'PITCHED' or note.get('visualSize', 'FULL') != 'FULL'
                    or note.get('beamCount') != 2 or note.get('augmentationDots', 0)
                    or note.get('tupletDivisor', 1) != 1 or note.get('articulations', 0) & (1 << 15 | 7 << 16)
                    or any(note.get(k) for k in ('crossStaffBeam', 'leadingRestBeats', 'followingRestBeats'))):
                break
            sides[direction][offset] = i
        else:
            order = {direction: [lane_at[offset] for offset in sorted(lane_at)]
                     for direction, lane_at in sides.items()}
            if all(len(lane_at) == slots and all(tuple(lane_at[i:i + 4]) in quartets
                   for i in range(0, slots, 4)) for lane_at in order.values()):
                voices.update((i, -direction) for direction, lane_at in order.items() for i in lane_at)
    return voices


def opposed_tie_origins(notes, links, beamed):
    """Separate two opposing stems tied into different written lengths."""
    if len(links) < 2:
        return {}
    attacks = defaultdict(list)
    for i, n in enumerate(notes):
        if not n.get('grace'):
            attacks[n['start']].append(i)

    def aligned(up, down):
        a, b = up['retainedTieHead'], down['retainedTieHead']
        if not a or not b or up['retainedStemDirection'] != 1 or down['retainedStemDirection'] != -1:
            return False
        for event, head in ((up, a), (down, b)):
            if (event.get('durationFallback') or event.get('retainedTremolo') or event.get('tupletActualNotes')
                    or event.get('octaveShift') or event['retainedPrintedVoiceSide']
                    or head.get('kind', 'PITCHED') != 'PITCHED' or head.get('visualSize', 'FULL') != 'FULL'
                    or head.get('crossStaffBeam') or head.get('tupletDivisor', 1) != 1
                    or type(head.get('staffStep')) is not int
                    or type(head.get('positionInMeasure')) not in (int, float)
                    or not 0 <= head['positionInMeasure'] <= 1):
                return False
        return (a['measureIndex'] == b['measureIndex'] and a['staffStep'] > b['staffStep']
                and abs(a['positionInMeasure'] - b['positionInMeasure']) <= .01)

    sides = {}
    for current, prior in links.items():
        up = notes[current]
        row = attacks[up['start']]
        if up['retainedStemDirection'] != 1 or len(row) != 2:
            continue
        other = row[0] if row[1] == current else row[1]
        if other not in links:
            continue
        down = notes[other]
        a, b = notes[prior], notes[links[other]]
        if (up['end'] == down['end'] or a['start'] != b['start'] or len(attacks[a['start']]) != 2
                or a['end'] != up['start'] or b['end'] != up['start']
                or a['tie_stop'] or b['tie_stop'] or a['sourceIdentity'] in beamed or b['sourceIdentity'] in beamed
                or not aligned(up, down) or not aligned(a, b)):
            continue
        sides[a['sourceIdentity']], sides[b['sourceIdentity']] = -1, 1
    return sides


def tied_eighth_voices(notes, links, bar_ends):
    """Separate a tied upper eighth from a simultaneous moving lower voice.

    Return the group order separately from the printed stem. The lower line
    takes the first free voice so its next attack stays in that same voice.
    """
    if not links or not any(notes[i]['retainedPianoHead'] and notes[i]['retainedStemDirection'] == 1
                            for i in links):
        return {}
    eighth = DIVISIONS // 2
    by_bar = defaultdict(list)
    for n in notes:
        if not n.get('grace'):
            by_bar[bisect_right(bar_ends, n['start'])].append(n)

    def ordinary(n):
        head = n['retainedPianoHead']
        return (head and type(n.get('measureIndex')) is int
                and head.get('clefBottomDiatonic') == 30 and not n.get('retainedTremolo')
                and not n.get('tupletActualNotes') and not n.get('boundedBeamPulse')
                and not n['retainedPrintedVoiceSide'] and not n['parallelLowerRest']
                and not n.get('durationFallback') and not n.get('octaveShift')
                and head.get('kind', 'PITCHED') == 'PITCHED'
                and head.get('visualSize', 'FULL') == 'FULL'
                and not any(head.get(k) for k in ('crossStaffBeam', 'augmentationDots',
                            'harmonicSemitones', 'openStringTouch', 'octaveShift'))
                and head.get('tupletDivisor', 1) == 1 and head.get('tupletNormalNotes', 1) == 1
                and type(head.get('staffStep')) is int
                and type(head.get('positionInMeasure')) in (int, float)
                and 0 <= head['positionInMeasure'] <= 1)

    def aligned(top, other):
        a, b = top['retainedPianoHead'], other['retainedPianoHead']
        return (other['end'] == top['end'] and other['measureIndex'] == top['measureIndex']
                and b['staffStep'] < a['staffStep'] and other['midi'] < top['midi']
                and abs(a['positionInMeasure'] - b['positionInMeasure']) <= .04)

    order = {}
    for current, earlier in links.items():
        top, prior = notes[current], notes[earlier]
        if (top['end'] - top['start'] != eighth or top['retainedStemDirection'] != 1
                or prior['retainedStemDirection'] != 1 or not ordinary(top) or not ordinary(prior)
                or not top['retainedPianoHead'].get('tiedFromPrevious')):
            continue
        if top['tie_start'] or prior['tie_stop'] or top['retainedPianoHead'].get('beamCount') != 1:
            continue
        # Reject interrupted or mixed runs. Every remaining lower attack must
        # be an independently stemmed eighth, right up to the barline.
        bar = bisect_right(bar_ends, top['start'])
        if bar >= len(bar_ends):
            continue
        lower = [n for n in by_bar[bar] if n is not top and n['end'] > top['start']]
        if (len(lower) < 2 or lower[-1]['end'] != bar_ends[bar]
                or any(not ordinary(n) or n['retainedStemDirection'] != -1
                       or n['tie_start'] or n['tie_stop'] or n['measureIndex'] != top['measureIndex']
                       or n['start'] != top['start'] + i * eighth or n['end'] - n['start'] != eighth
                       or n['retainedPianoHead'].get('beamCount') != 1 for i, n in enumerate(lower))
                or not aligned(top, lower[0])):
            continue
        split = [(top, 1), *((n, -1) for n in lower)]
        # A sustained chord may have a shared lower shaft. Only the
        # separately stemmed tied upper note continues into the next attack.
        others = [n for n in by_bar[bisect_right(bar_ends, prior['start'])]
                  if n is not prior and n['start'] == prior['start'] and n['end'] == prior['end']]
        if others:
            if (prior['end'] - prior['start'] != 2 * DIVISIONS
                    or not all(ordinary(n) and aligned(prior, n) and not n['tie_start'] and not n['tie_stop']
                               and n['retainedStemDirection'] <= 0 for n in others)
                    or not any(n['retainedStemDirection'] == -1 for n in others)
                    or any(n['retainedPianoHead'].get('unbeamedDurationBeats') != 2
                           for n in [prior, *others])):
                continue
            split.append((prior, 1))
            split.extend((n, -1) for n in others)
        for n, side in split:
            n['retainedPrintedVoiceSide'] = -side
            order[n['sourceIdentity']] = side
    return order


def displaced_short_rests(page, source_notes, written_clocks, bars):
    """Bind a displaced rest to the written clock of the independently sounding voice."""
    rests = [r for r in page['score'].get('rests', []) if rest_kind(r) == 'LITERAL'
             and r.get('durationBeats') in (.5, 1)]
    if not rests:
        return
    keys = {tuple(r.get(k) for k in ('measureIndex', 'staffIndex', 'staffCount')) for r in rests}
    lanes = defaultdict(list)
    for event, (start, duration, grace) in zip(page['events'], written_clocks):
        owner = event.get('sourceNoteIndex')
        if (grace or event.get('durationFallback') or type(owner) is not int
                or not 0 <= owner < len(source_notes)):
            continue
        note = source_notes[owner]
        if (note.get('kind', 'PITCHED') != 'PITCHED' or note.get('crossStaffBeam')
                or not all(isinstance(note.get(k), (int, float)) and math.isfinite(note[k])
                           for k in ('pageY', 'positionInMeasure', 'staffStep', 'clefBottomDiatonic'))):
            continue
        key = tuple(note.get(k) for k in ('measureIndex', 'staffIndex', 'staffCount'))
        if key in keys:
            lanes[key].append((start, duration, note))

    for rest in rests:
        if (not all(isinstance(rest.get(k), (int, float)) and math.isfinite(rest[k])
                           for k in ('pageY', 'pageHeight', 'positionInMeasure'))
                or not rest['pageHeight'] > 0):
            continue
        key = tuple(rest.get(k) for k in ('measureIndex', 'staffIndex', 'staffCount'))
        m = key[0]
        if type(m) is not int or not 0 <= m < len(bars):
            continue
        lane = lanes[key]
        rest_duration = ticks(rest['durationBeats'])

        def lower_witness(start, duration, note):
            separation = rest['pageY'] - note['pageY']
            if rest_duration != DIVISIONS // 2 or separation <= 1.25 * rest['pageHeight']:
                return False
            beam = note.get('beamCount')
            if not (beam == 1 and duration == rest_duration
                    or beam == 0 and duration == DIVISIONS and note.get('tiedFromPrevious')):
                return False
            below = [(s, d, lower) for s, d, lower in lane if lower.get('stemDirection', 0) < 0
                     and lower['clefBottomDiatonic'] == note['clefBottomDiatonic']
                     and lower['staffStep'] <= note['staffStep'] - 2]
            if not any(s + d == start and lower.get('beamCount') in (1, 2)
                       and d == DIVISIONS // (1 << lower['beamCount']) for s, d, lower in below):
                return False
            return beam == 1 or any(s == start + rest_duration for s, _, _ in below)

        def upper_witness(start, duration, note):
            beam = note.get('beamCount')
            if beam not in (1, 2) or duration != DIVISIONS // (1 << beam):
                return False
            separation = (note['pageY'] - rest['pageY']) / rest['pageHeight']
            if separation <= 1.75:
                # Above a ledger line the bulb can sit close to the lower voice.
                # Require a tied upper eighth ending at this rest in the same row.
                if not (separation > .9 and key[1:] == (0, 2) and beam == 1
                        and rest_duration == duration and any(
                            s + d == start and d == duration and upper.get('tiedFromPrevious')
                            and upper.get('stemDirection') == 1 and upper.get('beamCount') == 1
                            and upper['staffStep'] >= note['staffStep'] + 3
                            and upper['clefBottomDiatonic'] == note['clefBottomDiatonic']
                            and abs(upper['pageY'] - rest['pageY']) <= .4 * rest['pageHeight']
                            for s, d, upper in lane)):
                    return False
            if rest_duration == DIVISIONS and not (beam == 1 and any(
                    s + d == start and other.get('stemDirection', 0) > 0
                    and other['staffStep'] >= note['staffStep'] + 2 for s, d, other in lane)):
                return False
            return duration == rest_duration or any(
                s == start + duration and s + d == start + rest_duration
                and other.get('beamCount') == beam and other.get('stemDirection', 0) < 0
                for s, d, other in lane)

        matches = [
            (start, duration, note) for start, duration, note in lane
            if abs(note['positionInMeasure'] - rest['positionInMeasure']) < .008
            and (note.get('stemDirection', 0) < 0 and upper_witness(start, duration, note)
                 or note.get('stemDirection', 0) > 0 and lower_witness(start, duration, note))
        ]
        if not matches or len({(start, duration, note['stemDirection'], note['clefBottomDiatonic'])
                               for start, duration, note in matches}) != 1:
            continue
        start, _, note = min(matches, key=lambda x: abs(x[2]['pageY'] - rest['pageY']))
        end = start + rest_duration
        bar = bars[m]
        if not bar['start'] <= start < end <= bar['start'] + bar['length']:
            continue
        half_gaps = []
        for _, _, other in lane:
            steps = other['staffStep'] - note['staffStep']
            if steps and other['clefBottomDiatonic'] == note['clefBottomDiatonic']:
                half_gap = (note['pageY'] - other['pageY']) / steps
                if .10 * rest['pageHeight'] < half_gap < .50 * rest['pageHeight']:
                    half_gaps.append(half_gap)
        if len(half_gaps) < 2:
            continue
        half_gaps.sort()
        step = note['staffStep'] + round((note['pageY'] - rest['pageY']) / half_gaps[len(half_gaps) // 2])
        plausible_step = 10 <= step <= 24 if note['stemDirection'] < 0 else -10 <= step <= 0
        if plausible_step:
            yield dict(rest, start=start, end=end, restDisplay=note['clefBottomDiatonic'] + step)


def rest_led_columns(page, source, clocks, bars):
    """A printed triplet rest can coincide with the other voice's eighth chord."""
    step = DIVISIONS // 6
    rows = defaultdict(list)
    for r in page.get('score', {}).get('rests', ()):
        if (r.get('staffCount') == 2 and r.get('staffIndex') == 0 and rest_kind(r) == 'LITERAL'
                and abs(r.get('durationBeats', 0) - 1 / 6) < 1e-5):
            rows[r.get('measureIndex')].append(r)
    if not rows or len(source) != len(clocks):
        return
    attacks = defaultdict(set)
    for i, (start, duration, grace) in enumerate(clocks):
        n, event = source[i], page['events'][i]
        m = n.get('measureIndex')
        if (m in rows and not grace and duration == step and n.get('staffCount') == 2
                and n.get('staffIndex') == 0 and n.get('beamCount') == 2 and n.get('stemDirection') == 1
                and n.get('tupletDivisor') == event.get('tupletActualNotes') == 3
                and n.get('tupletNormalNotes') == event.get('tupletNormalNotes') == 2
                and event.get('sourceNoteIndex', i) == i and not event.get('durationFallback')):
            attacks[m].add(start)
    for m, rests in rows.items():
        if type(m) is not int or not 0 <= m < len(bars) or len(rests) < 4:
            continue
        positions = [r.get('positionInMeasure') for r in rests]
        if (not all(isinstance(x, (float, int)) and 0 <= x <= 1 for x in positions)
                or len(set(positions)) != len(positions)):
            continue
        bar = bars[m]
        if bar['length'] not in (len(rests) * 3 * step, (len(rests) + 1) * 3 * step):
            continue
        start = bar['start'] + bar['length'] - len(rests) * 3 * step
        slots = range(start, start + len(rests) * 3 * step, 3 * step)
        if attacks[m] != {t + k * step for t in slots for k in (1, 2)}:
            continue
        for r, t in zip(sorted(rests, key=lambda row: row['positionInMeasure']), slots):
            yield dict(r, start=t, end=t + step)


def rest_led_continuations(notes, printed_rests, bar_ends):
    """Keep an upstem triplet in its voice when its accompaniment switches staves."""
    step = DIVISIONS // 6
    rests = {a for a, b in printed_rests if b - a == step}
    if not rests:
        return {}, {}
    attacks = {}
    for n in notes:
        if (not n.get('grace') and n['end'] - n['start'] == step and n.get('retainedTupletRatio')
                and n.get('tupletActualNotes') == 3 and n.get('tupletNormalNotes') == 2
                and n.get('retainedStemDirection') == 1 and n.get('staffCount') == 2
                and n.get('staffIndex') == 0):
            attacks.setdefault(n['start'], n)
    previous, owners = {}, {}
    for rest in rests:
        if (rest + step in attacks and rest + 2 * step in attacks
                and bisect_right(bar_ends, rest) == bisect_right(bar_ends, rest + 2 * step)):
            owners[rest, rest + step] = attacks[rest + step]
            if rest - step in attacks and bisect_right(bar_ends, rest - step) == bisect_right(bar_ends, rest):
                previous[rest + step] = attacks[rest - step]
                previous[rest + 2 * step] = attacks[rest + step]
    return previous, owners

def tied_half_voices(page, source_notes, clocks):
    """Preserve repeated opposed stem groups when every lower-staff pitch carries a tie."""
    bars = defaultdict(list)
    for i, event in enumerate(page['events']):
        if event.get('staffIndex') == 1:
            bar = event.get('measureIndex')
            if type(bar) is not int or bar < 0:
                return {}
            bars[bar].append(i)
    previous, voices = {}, {}
    for bar, members in bars.items():
        if not 4 <= len(members) <= 8:
            continue
        start = clocks[members[0]][0]
        group, positions = {}, []
        for i in members:
            event = page['events'][i]
            owner = event.get('sourceNoteIndex', i)
            if type(owner) is not int or not 0 <= owner < len(source_notes):
                break
            note = source_notes[owner]
            step, direction = note.get('staffStep'), note.get('stemDirection')
            position = note.get('positionInMeasure')
            if (clocks[i] != (start, 2 * DIVISIONS, False)
                    or note.get('staffCount') != 2 or note.get('staffIndex') != 1
                    or note.get('measureIndex') != bar or type(step) is not int
                    or type(direction) is not int or direction not in (-1, 1)
                    or not isinstance(position, (float, int)) or not 0 <= position <= 1
                    or step in group or note.get('unbeamedDurationBeats') != 2
                    or note.get('tupletDivisor', 1) != 1 or note.get('kind', 'PITCHED') != 'PITCHED'
                    or note.get('visualSize', 'FULL') != 'FULL' or note.get('writtenAccidental', 2) != 2
                    or any(note.get(k) for k in ('crossStaffBeam', 'articulations', 'boundaryTies',
                           'augmentationDots', 'beamCount', 'harmonicSemitones', 'octaveShift'))):
                break
            positions.append(position)
            group[step] = (i, direction, event.get('midi'), note.get('tiedFromPrevious', False))
        else:
            up = [step for step, row in group.items() if row[1] == 1]
            down = group.keys() - set(up)
            if len(up) >= 2 and len(down) >= 2 and min(up) > max(down) and max(positions) - min(positions) < .04:
                previous[bar] = (start, group)
    for bar, (start, chord) in previous.items():
        if bar - 1 not in previous:
            continue
        before, prior = previous[bar - 1]
        if (start == before + 2 * DIVISIONS and prior.keys() == chord.keys()
                and all(row[3] and row[1:3] == prior[step][1:3] for step, row in chord.items())):
            for group in (prior, chord):
                for i, direction, _, _ in group.values():
                    voices[i] = -direction
    return voices


def displaced_second_voices(page, source_notes, clocks):
    """A close second can put the lowest head across the stem of a downstem chord."""
    columns = defaultdict(list)
    for i, event in enumerate(page['events']):
        if event.get('staffCount') != 2:
            continue
        owner = event.get('sourceNoteIndex')
        if type(owner) is not int or not 0 <= owner < len(source_notes):
            return {}
        n = source_notes[owner]
        bar, staff = event.get('measureIndex'), event.get('staffIndex')
        if n.get('staffCount') != 2 or n.get('measureIndex') != bar or n.get('staffIndex') != staff:
            return {}
        start, duration, grace = clocks[i]
        if not grace and 0 < duration <= DIVISIONS // 2:
            columns[bar, staff, start, duration].append((i, n))

    runs = defaultdict(list)
    for (bar, staff, start, duration), heads in columns.items():
        if len(heads) < 3 or any(
                n.get('beamCount') != 1 or n.get('unbeamedDurationBeats', 0)
                or n.get('stemDirection') not in (-1, 1) or type(n.get('staffStep')) is not int
                or type(n.get('positionInMeasure')) not in (int, float) or not 0 <= n['positionInMeasure'] <= 1
                or n.get('positionInMeasure') != heads[0][1].get('positionInMeasure')
                or n.get('kind', 'PITCHED') != 'PITCHED' or n.get('visualSize', 'FULL') != 'FULL'
                or n.get('augmentationDots') or n.get('crossStaffBeam')
                or n.get('tiedFromPrevious') or n.get('boundaryTies')
                for _, n in heads):
            continue
        heads.sort(key=lambda pair: pair[1]['staffStep'])
        steps = tuple(n['staffStep'] for _, n in heads)
        if (steps[1] - steps[0] != 1 or heads[0][1]['stemDirection'] != 1
                or len(set(steps)) != len(steps)):
            continue
        melody = heads[-1][1]['stemDirection'] == 1
        cut = len(heads) - int(melody)
        if (cut < 3 or any(n['stemDirection'] != -1 for _, n in heads[1:cut])
                or melody and steps[-1] - steps[-2] < 3):
            continue
        runs[bar, staff, duration, steps[:cut]].append((start, heads, melody))

    result = {}
    for (_, _, duration, _), run in runs.items():
        # Require a continuous accompaniment heard on its own, and a moving
        # part above it. Repeated identical block chords are not sufficient.
        run.sort(key=lambda item: item[0])
        if (all(melody for _, _, melody in run)
                or len({heads[-1][1]['staffStep'] for _, heads, melody in run if melody}) < 2
                or any(b[0] - a[0] != duration for a, b in zip(run, run[1:]))):
            continue
        for _, heads, melody in run:
            for i, _ in heads:
                result[i] = -1 if melody and i == heads[-1][0] else 1
    return result


def beamed_upper_line(page, source_notes, clocks, groups, measure_starts):
    """Keep a moving beamed line separate where a sustained chord catches up."""
    links = set()
    shared = set()
    for columns, bridges, _ in groups:
        for column in columns:
            if len(column) > 1:
                shared.update(column)
        for left, right, mask in zip(columns, columns[1:], bridges):
            if len(left) == len(right) == 1 and mask & 1:
                links.add((left[0], right[0]))
    if not links:
        return {}
    rows = defaultdict(lambda: defaultdict(list))
    for i, event in enumerate(page['events']):
        if event.get('staffCount') != 2:
            continue
        owner = event.get('sourceNoteIndex')
        if type(owner) is not int or not 0 <= owner < len(source_notes):
            return {}
        n = source_notes[owner]
        m, staff = event.get('measureIndex'), event.get('staffIndex')
        if (type(m) is not int or not 0 <= m < len(measure_starts) - 1
                or n.get('measureIndex') != m or n.get('staffCount') != 2 or n.get('staffIndex') != staff):
            return {}
        rows[m, staff][clocks[i][0]].append((i, n))
    result = {}
    for (m, _), attacks in rows.items():
        if len(attacks) < 3:
            continue
        upper = lower = ticks(measure_starts[m])
        sides = {}
        previous = None
        linked = False
        chords = 0
        for at, heads in sorted(attacks.items()):
            if at != upper or any(
                    clocks[i][2] or clocks[i][1] <= 0 or type(n.get('staffStep')) is not int
                    or type(n.get('positionInMeasure')) not in (int, float) or not 0 <= n['positionInMeasure'] <= 1
                    or n.get('stemDirection') not in (-1, 0, 1) or n.get('tupletDivisor', 1) != 1
                    or n.get('kind', 'PITCHED') != 'PITCHED' or n.get('visualSize', 'FULL') != 'FULL'
                    or n.get('crossStaffBeam') or n.get('octaveShift') or n.get('boundaryTies')
                    or n.get('tiedFromPrevious') or page['events'][i].get('tiedFromPrevious')
                    or n.get('articulations', 0) & (1 << 15 | 7 << 16) for i, n in heads):
                break
            heads.sort(key=lambda e: e[1]['staffStep'])
            i, high = heads[-1]
            if i in shared or high['stemDirection'] != 1 or high.get('beamCount') not in (1, 2):
                break
            upper += clocks[i][1]
            if len(heads) == 1:
                linked |= (previous, i) in links
            else:
                chord = heads[:-1]
                j, anchor = chord[-1]
                steps = {n['staffStep'] for _, n in chord if n['stemDirection'] == -1}
                positions = [n['positionInMeasure'] for _, n in heads]
                if (max(positions) - min(positions) > .045 or lower != at or len(chord) < 2 or anchor['stemDirection'] != -1
                        or high['staffStep'] - anchor['staffStep'] < 3
                        or len({n['staffStep'] for _, n in chord}) != len(chord)
                        or any(clocks[k][1] != clocks[j][1] or n['stemDirection'] != -1
                               and n['staffStep'] + 1 not in steps for k, n in chord)):
                    break
                lower += clocks[j][1]
                chords += 1
                sides.update((k, 1) for k, _ in chord)
            if upper > lower:
                break
            previous = i
            sides[i] = -1
        else:
            if linked and chords >= 2 and upper == lower == ticks(measure_starts[m + 1]):
                result.update(sides)
    return result
