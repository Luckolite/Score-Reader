# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Source-bound layout for a continuing accompaniment and an optional upper part."""
import hashlib
import json

from . import _mixed_staff_layout, grand_staff_export
from .navigation import _page_origin


def system_breaks(score, count):
    regions = score.get('measures') or ()
    if len(regions) != count:
        return set()
    result = set()
    previous = None
    for i, region in enumerate(regions):
        top, bottom = region.get('top'), region.get('bottom')
        if not (type(top) in (float, int) and type(bottom) in (float, int) and 0 <= top < bottom <= 1):
            previous = None
            continue
        if previous is not None and previous < top:
            result.add(i)
        previous = bottom
    return result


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
        witness.append((page.get('sourcePage'), _page_origin(page), len(page.get('measureBeats', ())),
                        page.get('printedGrandStaff'), page.get('printedMeasureContinuations'),
                        page.get('tablatureWarnings'), score.get('firstMeasureNumber'), score.get('openingPickup'),
                        score.get('measures'), notes, [occupancy(event) for event in page.get('events', ())],
                        [occupancy(rest) for rest in score.get('rests', ())]))
        if _mixed_staff_layout._BRACES in page:
            witness[-1] += (page[_mixed_staff_layout._BRACES],)
    return hashlib.sha256(json.dumps(witness, sort_keys=True, separators=(',', ':')).encode()).hexdigest()


def has_accompaniment(document):
    pages = grand_staff_export.roster_pages(document['pages'])
    proof = document.get(_FIELD)
    if isinstance(proof, dict) and proof.get('model') == _MODEL and proof.get('version') == 1:
        if proof.get('ownershipSha256') == _source_digest(pages):
            return True
    return _mixed_staff_layout.accompaniment(pages, system_breaks)


def has_braced_accompaniment(document):
    pages = grand_staff_export.roster_pages(document['pages'])
    return _mixed_staff_layout.accompaniment(pages, system_breaks, require_braces=True)


def retain(document):
    """Record the notation decision once after the source pages are assembled."""
    if has_accompaniment(document):
        pages = grand_staff_export.roster_pages(document['pages'])
        return dict(document, logicalStaffLayout=dict(version=1, model=_MODEL, ownershipSha256=_source_digest(pages)))
    if _FIELD in document:
        return {k: v for k, v in document.items() if k != _FIELD}
    return document


def playback(document):
    """Attach logical lanes before route projection without replacing physical staff data."""
    mixed = has_accompaniment(document)
    if not mixed and not any(_LOGICAL in event for page in document['pages'] for event in page['events']):
        return document, False
    pages = []
    for page in document['pages']:
        events = []
        for row in page['events']:
            if mixed:
                staff, count = _mixed_staff_layout.accompaniment_lane(row)
                events.append(dict(row, _logicalStaff=(count, staff)))
            elif _LOGICAL in row:
                events.append({k: v for k, v in row.items() if k != _LOGICAL})
            else:
                events.append(row)
        pages.append(dict(page, events=events))
    return (dict(document, pages=pages), mixed)


def sound_staff(row):
    """Playback-only lane. Geometry and symbol ownership still use the printed lane."""
    return row.get(_LOGICAL, (row['staffCount'], row['staffIndex']))
