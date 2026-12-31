# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Carry active signatures and proved next-page declarations across page edges."""
from ._written_bars import written_successor
from .navigation import _digest, _page_origin, source_pages_adjacent


def _last(changes, count, adjacent, fields):
    votes = {}
    for change in changes:
        bar = change['measureIndex']
        if type(bar) is int and (0 <= bar < count or count and adjacent and bar == count):
            votes.setdefault(bar, set()).add(tuple(change[k] for k in fields))
    # An ambiguous active change must not become authoritative by input order.
    latest = max((bar for bar, values in votes.items() if len(values) == 1), default=None)
    return next(iter(votes[latest])) if latest is not None else None


def stable_keys(score):
    """Use only unambiguous in-page changes for pitch repair and ornaments."""
    changes = {}
    for row in score.get('keyChanges', ()):
        bar = row['measureIndex']
        prior = changes.setdefault(bar, row)
        if prior is not None and prior['fifths'] != row['fifths']:
            changes[bar] = None
    return [changes[i] for i in sorted(changes) if changes[i] is not None]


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


def _edge_clefs(score, bar):
    lanes = {}
    for note in score.get('notes', ()):
        if note.get('measureIndex') != bar or note.get('kind', 'PITCHED') != 'PITCHED':
            continue
        count, staff, clef = (note.get(k) for k in ('staffCount', 'staffIndex', 'clefBottomDiatonic'))
        if type(count) is not int or type(staff) is not int or not 0 <= staff < count:
            return {}
        if type(clef) is int and clef >= 0:
            lane = count, staff
            if lane in lanes and lanes[lane] != clef:
                return {}
            lanes[lane] = clef
    return lanes


def bounded_meter_readings(score, count):
    """Yield only accepted optical readings tied to the current analysis raster."""
    from .clock_context import checked
    source = score.get('clockContextSource')
    if not isinstance(source, dict) or not source.get('meters'):
        return
    try:
        source = checked(source, len(score.get('notes', ())), count, len(score.get('rests', ())))
    except (KeyError, TypeError, ValueError):
        return
    origin = source['origin']
    if not origin['labelsSha256'] or not origin['rasterSha256']:
        return
    for row in source['meters']:
        bounds = row['bounds']
        num, den = row['numerator'], row['denominator']
        if (row['originalProducerAccepted'] and 0 <= row['measure'] < count
                and row['route'] == 'READER_BOUNDED' and row['status'] in ('OBSERVATION', 'SOURCE_PREMISE')
                and row['sampledMembers'] and row['sampledSha256'] and num > 0 and den > 0
                and 0 <= bounds['left'] < bounds['right'] and 0 <= bounds['top'] < bounds['bottom']
                and row['text']):
            if row['text'] == f'{num}/{den}':
                symbol = ''
            elif row['votes'] >= 2 and (row['text'], num, den) == ('\U0001d135', 2, 2):
                symbol = 'cut'
            elif row['votes'] >= 2 and (row['text'], num, den) == ('\U0001d134', 4, 4):
                symbol = 'common'
            else:
                continue
            yield row, symbol


def inherited_declaration(page, field, value):
    """Locate the actual outgoing change, never a numeric default or a disputed vote."""
    score = page['score']
    count = len(score['measures'])
    keys = field == 'key'
    changes = score.get('keyChanges' if keys else 'meterChanges', ())
    indices = {row['measureIndex'] for row in changes if 0 <= row['measureIndex'] <= count}
    for index in sorted(indices, reverse=True):
        readings = {row['fifths'] if keys else (row['numerator'], row['denominator'])
                    for row in changes if row['measureIndex'] == index}
        if index == count and len(readings) > 1:
            continue  # Disputed courtesy. The active interior declaration still applies.
        if readings != {value}:
            return None
        if not keys and index == 0 and page.get('inferredOpeningMeter'):
            return None
        result = {field + 'SourcePage': page['sourcePage'], field + 'SourceMeasure': index}
        origin = score.get('clockContextSource', {}).get('origin', {})
        if keys and origin.get('rasterSha256') and origin.get('labelsSha256'):
            result['keyOrigin'] = {key: origin[key] for key in ('width', 'height', 'rasterSha256', 'labelsSha256')}
        if not keys:
            # The meter can come from a rectified crop. Preserve its own coordinate
            # frame, never the dimensions of the projected display page.
            rows = [(row, symbol) for row, symbol in bounded_meter_readings(score, count)
                    if row['measure'] == index]
            identities = {(row['numerator'], row['denominator'], symbol) for row, symbol in rows}
            if len(identities) == 1 and next(iter(identities))[:2] == value:
                row, symbol = rows[0]
                evidence = {key: origin[key] for key in ('width', 'height', 'rasterSha256', 'labelsSha256')}
                evidence.update({key: row[key] for key in ('bounds', 'sampledSha256', 'sampledMembers',
                                                          'text', 'votes', 'route')})
                if symbol:
                    evidence['symbol'] = symbol
                result['meterEvidence'] = evidence
        return result
    return None


def omitted_page_evidence(previous, following):
    """Return printed context, or None when the physically adjacent seam is unproved."""
    left, right = previous['score'], following['score']
    count = len(left['measures'])
    if not count or not right['measures'] or not written_successor(previous, following):
        return None
    later = right.get('firstMeasureNumber', 0)
    numbered = written_successor(previous, following, require_numbers=True)
    if not numbered:
        # With no sequential numbers, require multiple written edge lanes and a
        # compact continuation with no independent opening gesture. Unknown clefs
        # can leave a hole in the witness, but cannot contradict an observed lane.
        incoming = _edge_clefs(right, 0)
        outgoing_clefs = _edge_clefs(left, count - 1)
        counts = {lane[0] for lane in incoming | outgoing_clefs}
        if (later or right.get('openingPickup') or right['measures'][0]['top'] > .14
                or any(mark['measureIndex'] == 0 for mark in right.get('tempoChanges', ()))
                or any(mark.get('measureBoundary') == count for mark in left.get('playbackDirections', ()))
                or any(mark.get('measureIndex') == count - 1 and mark.get('style') == 'light-heavy'
                       for mark in previous.get('printedBarlineStyles', ()))
                or len(counts) != 1 or len(incoming.keys() & outgoing_clefs.keys()) < 2
                or any(incoming[lane] != outgoing_clefs[lane] for lane in incoming.keys() & outgoing_clefs.keys())):
            return None
    prior_key, prior_meter = outgoing(left, count, True, None, None)
    keys = {row['fifths'] for row in right.get('keyChanges', ()) if row['measureIndex'] == 0}
    meters = {(row['numerator'], row['denominator']) for row in right.get('meterChanges', ())
              if row['measureIndex'] == 0}
    # Without sequential numbers, a disputed opening cannot prove continuity
    # for the other signature either. Identical staff declarations are one vote.
    if not numbered and (len(keys) > 1 or len(meters) > 1
                         or keys and prior_key is not None and prior_key not in keys
                         or meters and prior_meter is not None and prior_meter not in meters):
        return None
    return (None if keys else prior_key, None if meters else prior_meter)


def _empty(page):
    # Older events-only documents may not carry a measure roster.
    measures = page.get('measureBeats', page.get('score', {}).get('measures'))
    return measures is not None and not measures


def _bound_opening_context(page):
    witness = page.get('openingSignatureContext')
    if not isinstance(witness, dict):
        return {}
    origin = _page_origin(page)
    source = origin.get('documentSha256')
    physical = origin.get('physicalPageIndex')
    total = origin.get('physicalPageCount')
    if (not _digest(source) or source != witness.get('documentSha256')
            or type(physical) is not int or type(total) is not int or not 1 <= physical < total
            or page.get('sourcePage') != physical + 1 or witness.get('predecessor') != physical):
        return {}
    result = {}
    def earlier_source(field):
        page_number = witness.get(field, physical)
        return type(page_number) is int and 1 <= page_number <= physical

    key = witness.get('keyFifths')
    if (earlier_source('keySourcePage') and type(key) is int and -7 <= key <= 7
            and key == page.get('initialKeyFifths')):
        result['keyFifths'] = key
    meter = witness.get('meter')
    if (earlier_source('meterSourcePage') and isinstance(meter, list) and len(meter) == 2
            and all(type(n) is int and 1 <= n <= 32 for n in meter)
            and not meter[1] & (meter[1] - 1) and meter == page.get('initialMeter')):
        result['meter'] = tuple(meter)
    return result


def openings(pages, key, meter=None, *, page_keys=False, evidence_only=False):
    inferred = None
    # The first selected page may have replaced document defaults with a proved
    # predecessor. Only zero fifths and the default 4/4 permit that substitution.
    first = _bound_opening_context(pages[0]) if pages else {}
    defaults = (key, meter) if evidence_only else (
        0 if 'keyFifths' in first else key, (4, 4) if 'meter' in first else meter)
    for i, page in enumerate(pages):
        if page_keys:
            key = page.get('initialKeyFifths', key)
        context = _bound_opening_context(page)
        key = context.get('keyFifths', key)
        meter = context.get('meter', meter)
        yield page, key, meter
        if i + 1 < len(pages):
            score = page.get('score', {})
            count = len(page.get('measureBeats', score.get('measures', ())))
            following = pages[i + 1]
            if not source_pages_adjacent(page, following):
                key, meter = defaults
                # A caller-supplied sequence may have an intentional decode
                # fallback. It is not evidence of an optical declaration.
                origin = _page_origin(following)
                document = origin.get('documentSha256')
                if (not evidence_only and 'openingSignatureContext' not in following and _digest(document)
                        and document == _page_origin(page).get('documentSha256')
                        and type(origin.get('physicalPageIndex')) is int
                        and following.get('sourcePage') == origin['physicalPageIndex'] + 1):
                    key = following.get('initialKeyFifths', key)
                    meter = tuple(following['initialMeter']) if 'initialMeter' in following else meter
                continue
            adjacent = not _empty(following) and not printed_restart(page, following)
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
