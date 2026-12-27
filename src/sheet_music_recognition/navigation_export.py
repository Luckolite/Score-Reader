# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Written navigation, independent of the expanded MIDI playback route."""
from copy import deepcopy
import math

from .musicxml_notation import element, ticks


# ScorePlaybackDirection.Kind wire IDs. Destinations start the following bar,
# while instructions at a boundary close the preceding one.
_SIGNS = {0: 'segno', 3: 'coda'}
_COMMANDS = {1: 'To Coda', 2: 'D.S. al Coda', 7: 'D.C.', 8: 'D.S.', 9: 'D.C. al Fine',
             10: 'D.S. al Fine', 11: 'D.C. al Coda', 12: 'Fine'}


def bind_page(pages, index, bars):
    """A terminal destination opens a bar only across a proved printed seam."""
    from .navigation import _bound_source_adjacent, source_pages_adjacent

    current = pages[index]
    score = current['score']
    bind(score, bars)
    if not index or not bars:
        return
    previous = pages[index - 1]
    left = previous['score']
    count = len(previous['measureBeats'])
    written_count = count - len(previous.get('printedMeasureContinuations', ()))
    start, following = left.get('firstMeasureNumber'), score.get('firstMeasureNumber')
    if (not count or type(start) is not int or start <= 0 or type(following) is not int
            or following != start + written_count):
        return

    def signs(source, boundary, beats=None):
        for mark in source.get('playbackDirections', ()):
            kind = mark.get('kind')
            if type(kind) is not int or kind not in _SIGNS:
                continue
            beat = (mark.get('details') or {}).get('quarterBeatOffset', 0)
            if _written_boundary(mark.get('measureBoundary'), beat, beats) == boundary:
                yield mark

    # An exact full-bar offset already has a written owner on the left.
    terminal = list(signs(left, count, previous['measureBeats']))
    if (len(terminal) == 1 and terminal[0]['measureBoundary'] == count
            and not any(signs(score, 0)) and source_pages_adjacent(previous, current)
            and _bound_source_adjacent(previous, current)):
        bind(dict(playbackDirections=[dict(terminal[0], measureBoundary=0)]), bars)


def bind(score, bars):
    for row in score.get('playbackDirections', ()):
        kind, index = row.get('kind'), row.get('measureBoundary')
        if type(kind) is not int or type(index) is not int or not 0 <= index <= len(bars):
            continue
        if kind == 13 and 0 < index < len(bars):
            # ScorePlaybackDirection.provedMeasureRepeat, including the glyph witness.
            details = row.get('details') or {}
            identity = details.get('eventId', '')
            proof = details.get('evidence') or ()
            if (isinstance(identity, str) and identity.startswith('measure-repeat:')
                    and details.get('quarterBeatOffset', 0) == 0 and details.get('end') is None
                    and type(details.get('totalPlays')) is int and details['totalPlays'] == 1
                    and details.get('printedText') == '%' and len(proof) == 1
                    and proof[0].get('sourceId') == identity and proof[0].get('printedText') == '%'):
                bars[index]['simile'] = True
            continue
        if kind not in _SIGNS and kind not in _COMMANDS:
            continue
        details = row.get('details') or {}
        beat = details.get('quarterBeatOffset', 0)
        if type(beat) not in (float, int) or not math.isfinite(beat) or beat < 0:
            continue
        if kind in _COMMANDS and beat == 0 and index:
            index -= 1
            offset = bars[index]['length']
        elif index < len(bars):
            offset = ticks(beat)
            if offset > bars[index]['length']:
                continue
        else:
            continue
        label = (details.get('printedText') or '').strip()
        if kind in _SIGNS and label in ('', '𝄋', '𝄌'):
            tag, text = _SIGNS[kind], None
        else:
            tag, text = 'words', label or _COMMANDS[kind]
            if not label and kind in (2, 7, 8, 9, 10, 11):
                text += {'PLAY': ' (with repeats)', 'SKIP': ' (without repeats)'}.get(
                    details.get('afterJumpRepeats'), '')
        bar = bars[index]
        bar.setdefault('navigation', []).append((bar['start'] + offset, tag, text))


def write(measure, bar):
    for tick, tag, text in dict.fromkeys(bar.get('navigation', ())):
        direction = element(measure, 'direction', placement='above')
        element(element(direction, 'direction-type'), tag, text)
        element(direction, 'offset', tick - bar['start'])


def _written_boundary(bar, offset, beats):
    """Use exact page-local lengths, before MusicXML tick rounding."""
    if type(bar) is not int or bar < 0 or type(offset) not in (float, int):
        return None
    if offset == 0:
        return bar
    if beats is not None and bar < len(beats) and offset == beats[bar]:
        return bar + 1
    return None


def repeat_barlines(score, beats):
    """Keep written repeat glyphs independently of playback route resolution."""
    measure_count = len(beats)
    forward, backward = set(), {}
    directions = score.get('playbackDirections', ())
    ending_groups = {(d.get('details') or {}).get('repeatGroupId')
                     for d in directions if d.get('kind') == 6}
    for direction in directions:
        details = direction.get('details') or {}
        boundary, event_id = direction.get('measureBoundary'), details.get('eventId', '')
        kind = direction.get('kind')
        boundary = _written_boundary(boundary, details.get('quarterBeatOffset', 0), beats)
        if kind not in (4, 5) or boundary is None or not isinstance(event_id, str):
            continue
        prefix = 'printed-repeat-start:v1:' if kind == 4 else 'printed-repeat-end:v1:'
        sources = {e.get('sourceId', '') for e in details.get('evidence', ())}
        local = event_id.startswith('printed-repeat:') and event_id in sources
        joined = event_id.startswith('document:printed-repeat:') and any(s.startswith(prefix) for s in sources)
        if not (local or joined):
            continue
        if kind == 4 and 0 <= boundary < measure_count:
            forward.add(boundary)
        if kind == 5 and 0 < boundary <= measure_count:
            plays = details.get('totalPlays', 2)
            # Retain the printed glyph, without a disputed explicit count.
            if details.get('repeatGroupId') in ending_groups or backward.get(boundary, plays) != plays:
                plays = 2
            backward[boundary] = plays
    for event in score.get('expressiveEvents', ()):
        event_id, anchor = event.get('eventId', ''), event.get('start') or {}
        boundary = anchor.get('measureIndex')
        if (not isinstance(event_id, str) or not event_id.startswith('unresolved-printed-repeat:')
                or event.get('kind') != 'UNRESOLVED_DIRECTION' or event.get('scope') != 'UNRESOLVED'
                or event.get('end') is not None or anchor.get('quarterBeatOffset') != 0
                or type(boundary) is not int):
            continue
        sources = {e.get('sourceId') for e in event.get('evidence', ())}
        if 0 <= boundary < measure_count and 'printed-repeat-start:v1:' + event_id in sources:
            forward.add(boundary)
        if 0 < boundary <= measure_count and 'printed-repeat-end:v1:' + event_id in sources:
            backward.setdefault(boundary, 2)
    return forward, backward


def endings(score, count, continuations, beats=None):
    """Only complete, source-backed spans can own both edges of a volta."""
    spans = []
    for direction in score.get('playbackDirections', ()):
        if direction.get('kind') != 6:
            continue
        details = direction.get('details') or {}
        start = _written_boundary(direction.get('measureBoundary'), details.get('quarterBeatOffset', 0), beats)
        anchor = details.get('end') or {}
        end = _written_boundary(anchor.get('measureIndex'), anchor.get('quarterBeatOffset'), beats)
        passes = details.get('passes')
        plays = details.get('totalPlays')
        identity = details.get('eventId')
        if (type(start) is not int or type(end) is not int or not 0 <= start < end <= count
                or start in continuations or end in continuations
                or type(plays) is not int or not 2 <= plays <= 128 or not passes
                or not isinstance(passes, list) or any(type(n) is not int or not 1 <= n <= plays for n in passes)
                or len(set(passes)) != len(passes) or not isinstance(identity, str)):
            continue
        sources = {e.get('sourceId', '') for e in details.get('evidence', ())}
        if identity.startswith('printed-repeat:') and identity in sources:
            # Local directions retain pass numbers but not the right hook.
            opened = plays in passes
        elif identity.startswith('document:printed-repeat:'):
            hooks = {source.split(':')[2] for source in sources
                     if source.startswith(('printed-ending-span:v1:true:', 'printed-ending-span:v1:false:'))}
            if len(hooks) != 1:
                continue
            opened = hooks == {'true'}
        else:
            continue
        spans.append((start, end, ', '.join(map(str, passes)), details.get('printedText') or '',
                      'discontinue' if opened else 'stop'))
    # Overlapping spans cannot share a MusicXML barline. Drop both, never half a pair.
    left, right = {}, {}
    ordered = sorted(set(spans))
    previous_end = 0
    for i, (start, end, number, text, close) in enumerate(ordered):
        if start >= previous_end and (i+1 == len(ordered) or ordered[i+1][0] >= end):
            left[start] = number, text
            right[end] = number, close
        previous_end = max(previous_end, end)
    return left, right


def document_endings(pages, bars, continuations):
    """Place both edges together before joining physical measures across systems."""
    from .navigation import written_repeat_spans
    marks = list(written_repeat_spans(pages))
    if not marks:
        return
    starts, stops = endings({'playbackDirections': marks}, len(bars), continuations)
    for start, end in zip(starts, stops, strict=True):
        if any(bar['endingStart'] or bar['endingStop'] for bar in bars[start:end]):
            continue
        bars[start]['endingStart'] = starts[start]
        bars[end - 1]['endingStop'] = stops[end]


_MUSIC = {'note', 'backup', 'forward'}
_SPANS = {'tie', 'tied', 'slur', 'glissando', 'slide', 'wavy-line', 'hammer-on', 'pull-off',
          'other-notation', 'octave-shift', 'pedal', 'wedge'}


def _repeatable(source, target):
    # No cross-bar links, mid-bar clef changes or competing rest notation.
    return (len(source.findall('attributes')) == len(target.findall('attributes')) == 1
            and source.find('attributes/measure-style/multiple-rest') is None
            and target.find('attributes/measure-style') is None
            and not any(node.tag in _SPANS for node in source.iter())
            and all(n.find('rest') is not None and n.find('notations') is None
                    and n.find('rest').get('measure') != 'yes' for n in target.findall('note')))


def measure_repeats(root, bars):
    """MusicXML requires the repeated notes as well as the one-bar shorthand."""
    copies = {}
    if not any(b.get('simile') for b in bars):
        return copies
    parts = [part.findall('measure') for part in root.findall('part')]
    active = False
    for i, bar in enumerate(bars):
        if not active and not bar.get('simile'):
            continue
        previous = bars[i-1]
        repeat = (i > 0 and bar.get('simile', False) and not bar.get('joined') and not previous.get('joined')
                  and all(bar[k] == previous[k] for k in ('sourcePageIndex', 'meter', 'key', 'length'))
                  and all(_repeatable(part[i-1], part[i]) for part in parts)
                  and any(part[i-1].find('note/pitch') is not None
                          or part[i-1].find('note/unpitched') is not None for part in parts))
        if not active and not repeat:
            continue
        for part in parts:
            target = part[i]
            if repeat != active:
                style = element(target.find('attributes'), 'measure-style')
                element(style, 'measure-repeat', 1 if repeat else None, type='start' if repeat else 'stop')
            if repeat:
                # Keep this bar's own tempo, navigation, layout and barlines.
                music = [deepcopy(n) for n in part[i-1] if n.tag in _MUSIC]
                children = [n for n in target if n.tag not in _MUSIC]
                at = next((j for j, n in enumerate(children)
                           if n.tag == 'barline' and n.get('location') == 'right'), len(children))
                target[:] = children[:at] + music + children[at:]
        if repeat:
            copies[i] = copies.get(i - 1, i - 1)
        active = repeat
    return copies
