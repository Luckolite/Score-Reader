# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Carry active signatures and proved next-page declarations across page edges."""
from .navigation import source_pages_adjacent


def _last(changes, count, adjacent, fields):
    active = None
    courtesy = set()
    for change in changes:
        bar = change['measureIndex']
        if type(bar) is not int or bar < 0:
            continue
        if count and bar == count and adjacent:
            courtesy.add(tuple(change[k] for k in fields))
        elif bar < count and (active is None or bar >= active['measureIndex']):
            active = change
    if len(courtesy) == 1:
        return courtesy.pop()
    return tuple(active[k] for k in fields) if active is not None else None


def outgoing(score, count, adjacent, key, meter):
    """A signature at measure_count belongs only to the immediate next page."""
    keys = _last(score.get('keyChanges', ()), count, adjacent, ('fifths',))
    meters = _last(score.get('meterChanges', ()), count, adjacent, ('numerator', 'denominator'))
    return (keys[0] if keys else key), (meters or meter)


def printed_restart(previous, following):
    """The same numbered resets as ScorePageTimeline, excluding overlapping bar numbers."""
    left = previous.get('score', {}).get('firstMeasureNumber', 0)
    right = following.get('score', {}).get('firstMeasureNumber', 0)
    return type(right) is int and (right == 1 or type(left) is int and 0 < right < left)


def _empty(page):
    # Older events-only documents may not carry a measure roster.
    measures = page.get('measureBeats', page.get('score', {}).get('measures'))
    return measures is not None and not measures


def openings(pages, key, meter=None, *, page_keys=False):
    inferred = None
    for i, page in enumerate(pages):
        if page_keys:
            key = page.get('initialKeyFifths', key)
        yield page, key, meter
        if i + 1 < len(pages):
            score = page.get('score', {})
            count = len(page.get('measureBeats', score.get('measures', ())))
            following = pages[i + 1]
            adjacent = (not _empty(following) and source_pages_adjacent(page, following)
                        and not printed_restart(page, following))
            # An unnumbered system can start a second arrangement only with later
            # corroboration. Consult the shared resolver lazily for actual previews.
            if (adjacent and count and not following.get('score', {}).get('firstMeasureNumber')
                    and i + 2 < len(pages)
                    and any(row.get('measureIndex') == count for field in ('keyChanges', 'meterChanges')
                            for row in score.get(field, ()))):
                if inferred is None:
                    inferred = set()
                    if (all('measureBeats' in p for p in pages)
                            and sum(bool(p.get('score', {}).get('firstMeasureNumber')) for p in pages) >= 2):
                        from .navigation import arrangement_ranges
                        inferred = {part['firstPage'] for part in arrangement_ranges(pages)[1:]}
                adjacent = i + 1 not in inferred
            key, meter = outgoing(score, count, adjacent, key, meter)
