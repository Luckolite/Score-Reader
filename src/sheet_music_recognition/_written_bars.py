# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Check page numbering independently of the physical adjacency and musical evidence."""


def written_successor(previous, following, *, require_numbers=False):
    left, right = previous.get('score', {}), following.get('score', {})
    a, b = left.get('firstMeasureNumber', 0), right.get('firstMeasureNumber', 0)
    pickup = left.get('openingPickup', False)
    # Arrangement ranges restart at printed one, including after a page with only a pickup.
    if (type(a) is not int or type(b) is not int or min(a, b) < 0 or b == 1
            or type(pickup) is not bool or pickup and a > 1 or right.get('openingPickup')):
        return False
    if b == 0 or a == 0 and not pickup:
        return not require_numbers
    # Use written ordinals, exactly as in the score export. A proved pickup
    # is numbered zero and two continued system fragments make one bar.
    bars = left.get('measures', ())
    joins = previous.get('printedMeasureContinuations', [])
    count = len(previous.get('measureBeats', bars))
    if not count or not isinstance(joins, list) or joins and len(bars) != count:
        return False
    last = -1
    for i in joins:
        if type(i) is not int or not last + 1 < i < len(bars):
            return False
        low, high = bars[i - 1].get('bottom'), bars[i].get('top')
        if (type(low) not in (int, float) or type(high) not in (int, float)
                or not 0 <= low < high <= 1
                or bars[i - 1].get('cadenceQuarterBeats') or bars[i].get('cadenceQuarterBeats')):
            return False
        last = i
    return (0 if pickup else a) + count - len(joins) == b
