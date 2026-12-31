# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Source-bound layout for a continuing accompaniment and an optional upper part."""
import hashlib
import json

from . import _mixed_staff_layout, grand_staff_export
from .navigation import _bound_source_adjacent, _digest, _page_origin


def starts_system_after(previous, current):
    """A full leftward return can separate rows whose tilted ends overlap."""
    a, b = previous.get('top'), previous.get('bottom')
    c, d = current.get('top'), current.get('bottom')
    if not (all(type(x) in (float, int) for x in (a, b, c, d)) and 0 <= a < b <= 1 and 0 <= c < d <= 1):
        return False
    if b < c:
        return True
    edges = current.get('left'), current.get('right'), previous.get('left'), previous.get('right')
    return (all(type(x) in (float, int) for x in edges)
            and 0 <= edges[0] < edges[1] < edges[2] < edges[3] <= 1
            and a < c and b < d and (c - a) + (d - b) > .1 * ((d - c) + (b - a)))


def system_breaks(score, count):
    regions = score.get('measures') or ()
    if len(regions) != count:
        return set()
    return {i for i in range(1, count) if starts_system_after(regions[i-1], regions[i])}


_FIELD = 'logicalStaffLayout'
_MODEL = 'voice-over-piano'
_LOGICAL = '_logicalStaff'


def _source_digest(pages):
    """Bind the decision to the inputs of the optical roster proof, excluding playback edits."""
    def occupancy(row):
        return tuple(row.get(k) for k in ('measureIndex', 'staffCount', 'staffIndex'))

    witness = []
    for page in pages:
        score = page.get('score', {})
        notes = [(*occupancy(note), *(note.get(k) for k in ('pageY', 'clefBottomDiatonic', 'kind', 'crossStaffBeam')))
                 for note in score.get('notes', ())]
        events = [occupancy(event) + (event['sourceNoteIndex'],) if 'sourceNoteIndex' in event
                  else occupancy(event) for event in page.get('events', ())]
        witness.append((page.get('sourcePage'), _page_origin(page), len(page.get('measureBeats', ())),
                        page.get('printedGrandStaff'), page.get('printedMeasureContinuations'),
                        page.get('tablatureWarnings'), score.get('firstMeasureNumber'), score.get('openingPickup'),
                        score.get('measures'), notes, events,
                        [occupancy(rest) for rest in score.get('rests', ())]))
        if _mixed_staff_layout._BRACES in page:
            witness[-1] += (page[_mixed_staff_layout._BRACES],)
            if 'pageLayout' in page:
                witness[-1] += (page['pageLayout'],)
        if any(note.get('crossStaffBeam') for note in score.get('notes', ())):
            witness[-1] += (score.get('beamSource'),)
    return hashlib.sha256(json.dumps(witness, sort_keys=True, separators=(',', ':')).encode()).hexdigest()


def has_accompaniment(document):
    pages = grand_staff_export.roster_pages(document['pages'])
    proof = document.get(_FIELD)
    if isinstance(proof, dict) and proof.get('model') == _MODEL and proof.get('version') == 1:
        if proof.get('ownershipSha256') == _source_digest(pages) or _selected(proof, pages):
            return True
    return _mixed_staff_layout.accompaniment(pages, system_breaks)


def _independent_arrangement(previous, following):
    left, right = _page_origin(previous), _page_origin(following)
    a, b = left.get('documentSha256'), right.get('documentSha256')
    if a != b and all(_digest(o.get(k)) for o in (left, right)
                      for k in ('documentSha256', 'rasterSha256')):
        return True
    earlier, later = (p.get('score', {}).get('firstMeasureNumber', 0)
                      for p in (previous, following))
    return (_bound_source_adjacent(previous, following)
            and type(earlier) is int and type(later) is int
            and (later == 1 or 0 < later < earlier))


def _arrangements(pages):
    """Independent sources and printed restarts delimit proofs. A gap never does."""
    start = 0
    for i in range(1, len(pages)):
        if _independent_arrangement(pages[i - 1], pages[i]):
            yield start, i
            start = i
    if pages:
        yield start, len(pages)


def accompaniment_pages(document):
    # Keep proof within bound written runs, including across selected contiguous pages.
    pages = document['pages']
    roster = grand_staff_export.roster_pages(pages)
    if not roster:
        return frozenset()
    first = next(i for i, page in enumerate(pages) if page is roster[0])
    end = first + len(roster)
    if has_accompaniment(document):
        return frozenset(range(first, end))
    eligible = set()
    for start, stop in _arrangements(roster):
        if start == 0 and stop == len(roster):  # The entire run already rejected above.
            break
        if _mixed_staff_layout.accompaniment(roster[start:stop], system_breaks):
            eligible.update(range(first + start, first + stop))
    return frozenset(eligible)


def accompaniment_counts(page):
    """Read the physical widths of already-proved systems, including their silent bars."""
    score = page['score']
    size = len(page['measureBeats'])
    stops = _mixed_staff_layout.system_stops(page, system_breaks)
    counts = {n['measureIndex']: n['staffCount'] for n in score.get('notes', ())}
    counts.update(_mixed_staff_layout._braces(page, score['measures'], stops))
    result = {}
    for start, end in zip(stops, stops[1:]):
        count = next((counts[i] for i in range(start, end) if i in counts), None)
        result.update(dict.fromkeys(range(start, end), count))
    return result


def has_braced_accompaniment(document):
    pages = grand_staff_export.roster_pages(document['pages'])
    # A single exported brace spans all arrangements. Each must prove it.
    return bool(pages) and all(_mixed_staff_layout.accompaniment(
        pages[start:stop], system_breaks, require_braces=True) for start, stop in _arrangements(pages))


_NAMED = 'named-upper-entry'


def _named_digest(pages, names):
    # Keep the saved fingerprint stable across playback-only timing edits.
    # Local tie evidence is checked separately when reusing a named layout.
    records = []
    for p in pages:
        events = [(e.get('sourceNoteIndex'), e.get('staffCount'), e.get('staffIndex'),
                   e.get('measureIndex')) for e in p['events']]
        records.append((p['score'], events, len(p.get('measureBeats', ())),
                        [p.get(key) for key in ('sourcePage', 'width', 'height', 'printedSystemBraces',
                                               'printedGrandStaff', 'printedMeasureContinuations',
                                               'tablatureWarnings', 'transpose', 'transpositions')]))
    return hashlib.sha256(json.dumps((names, records), sort_keys=True, separators=(',', ':')).encode()).hexdigest()


def named_entry(document):
    """Both notation and playback consume the same source-bound role decision."""
    from .printed_staff_labels import _entry_source, upper_entry
    pages = document['pages']
    proof = document.get(_FIELD)
    if isinstance(proof, dict) and proof.get('model') == _NAMED and proof.get('version') == 1:
        names = proof.get('names')
        if (isinstance(names, list) and len(names) == 4 and all(isinstance(n, str) and n for n in names)
                and (proof.get('ownershipSha256') == _named_digest(pages, names)
                     or _selected(proof, pages))):
            # The source fingerprint excludes performance pitch and timing. A
            # local tie still needs matching event owners, pitch and continuity
            # on every retained page, including a shorter page selection.
            try:
                if all(_entry_source(page) for page in pages
                       if any(n.get('tiedFromPrevious') for n in page['score']['notes'])
                       or any(e.get('tiedFromPrevious') for e in page['events'])):
                    return dict(enumerate(names))
            except (KeyError, TypeError, ValueError, IndexError, AttributeError):
                return {}
            return {}
    # MusicXML uses a single part list. Never borrow a caption or a sighting
    # from another work, even if both works happen to use the same roster.
    names = {}
    for start, stop in _arrangements(pages):
        current = upper_entry(pages[start:stop])
        if not current or names and current != names:
            return {}
        names = current
    return names


def _page_key(page, names):
    return _named_digest([page], names) if names else _source_digest([page])


def _selection_key(proof, keys):
    fields = (proof['model'], proof.get('names'), proof.get('ownershipSha256'), keys)
    return hashlib.sha256(json.dumps(fields, separators=(',', ':')).encode()).hexdigest()


def _selected(proof, pages):
    """A shorter contiguous selection must match the proved physical pages exactly."""
    keys = proof.get('pageKeys')
    if (not pages or not isinstance(keys, list) or len(keys) <= len(pages)
            or not all(_digest(k) for k in keys)
            or proof.get('selectionSha256') != _selection_key(proof, keys)):
        return False
    counts = {note.get('staffCount') for p in pages for note in p['score']['notes']}
    # One page may show all four players but lack repeated labels of its own.
    # Keep the separate accompaniment rule for ordinary two-staff scores.
    if proof['model'] == _NAMED:
        if not counts or not counts <= {3, 4}:
            return False
    elif counts != {2, 3}:
        return False
    selected = [_page_key(p, proof.get('names')) for p in pages]
    if selected[0] not in keys:
        return False
    first = keys.index(selected[0])
    return keys[first:first + len(selected)] == selected


def _retain_proof(document, pages, proof):
    # Only one uninterrupted, bound work can certify shorter page selections.
    if len(pages) > 1 and all(_bound_source_adjacent(left, right)
                              and not _independent_arrangement(left, right)
                              for left, right in zip(pages, pages[1:])):
        keys = [_page_key(page, proof.get('names')) for page in pages]
        proof.update(pageKeys=keys, selectionSha256=_selection_key(proof, keys))
    return dict(document, logicalStaffLayout=proof)


def retain(document):
    """Record the notation decision once after the source pages are assembled."""
    if has_accompaniment(document):
        pages = grand_staff_export.roster_pages(document['pages'])
        return _retain_proof(document, pages, dict(version=1, model=_MODEL, ownershipSha256=_source_digest(pages)))
    entry = named_entry(document)
    if entry:
        names = [entry[i] for i in range(4)]
        pages = document['pages']
        return _retain_proof(document, pages, dict(version=1, model=_NAMED, names=names,
                                                   ownershipSha256=_named_digest(pages, names)))
    if _FIELD in document:
        return {k: v for k, v in document.items() if k != _FIELD}
    return document


def playback(document):
    """Attach logical lanes and return the exact source pages proved for playback."""
    eligible = accompaniment_pages(document)
    entry = not eligible and named_entry(document)
    if not eligible and not entry and not any(_LOGICAL in event for page in document['pages'] for event in page['events']):
        return document, eligible
    pages = []
    for i, page in enumerate(document['pages']):
        events = []
        for row in page['events']:
            if i in eligible:
                staff, count = _mixed_staff_layout.accompaniment_lane(row)
                events.append(dict(row, _logicalStaff=(count, staff)))
            elif entry:
                events.append(dict(row, _logicalStaff=(4, row['staffIndex'] + 4 - row['staffCount'])))
            elif _LOGICAL in row:
                events.append({k: v for k, v in row.items() if k != _LOGICAL})
            else:
                events.append(row)
        pages.append(dict(page, events=events))
    return dict(document, pages=pages), eligible


def sound_staff(row):
    """Playback-only lane. Geometry and symbol ownership still use the printed lane."""
    return row.get(_LOGICAL, (row['staffCount'], row['staffIndex']))
