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


def openings(pages, key, meter=None, *, page_keys=False):
    for i, page in enumerate(pages):
        if page_keys:
            key = page.get('initialKeyFifths', key)
        yield page, key, meter
        if i + 1 < len(pages):
            score = page.get('score', {})
            count = len(page.get('measureBeats', score.get('measures', ())))
            key, meter = outgoing(score, count, source_pages_adjacent(page, pages[i+1]), key, meter)
