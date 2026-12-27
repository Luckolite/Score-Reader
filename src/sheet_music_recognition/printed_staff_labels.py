# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Opening part names from staff-aligned printed instrument captions."""

from collections import defaultdict
import re

from . import clock_context, part_pitch
from ._written_bars import written_successor
from .navigation import _bound_source_adjacent

_ALIASES = {'vln.': 'violin', 'vla.': 'viola', 'vc.': 'cello', 'pno.': 'piano',
            'fl.': 'flute', 'ob.': 'oboe', 'cl.': 'clarinet', 'bsn.': 'bassoon'}

# Validate the same instrument vocabulary as the source-bound part-word producer.
_PART = re.compile(
    r'(?:for )?(?:(?:soprano|alto|tenor|bass|treble|descant) )?'
    r'(?:violin|viola|cello|piano|harp|guitar|flute|clarinet|oboe|bassoon|trumpet|trombone|'
    r'horn|tuba|saxophone|recorder|percussion|drums|voices?|vocals?|vln[.]|vla[.]|vc[.]|'
    r'fl[.]|cl[.]|ob[.]|bsn[.]|pno[.])(?: (?:solo|duet|part|[1-9]|i{1,3}))?')

_SOURCE = "printed-staff-label"


def owns(event):
    evidence = event.get("evidence", ())
    return (event.get("kind") == "UNRESOLVED_DIRECTION"
            and event.get("qualifierText") == _SOURCE and len(evidence) == 1
            and evidence[0].get("sourceId") == _SOURCE)


def opening_labels(events, pages=()):
    labels = {}
    for event in events:
        if not owns(event) or event.get("startTick") != 0:
            continue
        name = event["evidence"][0]["printedText"]
        staff = event["staffIndex"]
        labels.setdefault((staff, event["staffCount"]), name)
        labels.setdefault(staff, name)
    if pages:
        try:
            confirmed = _confirmed(pages, labels)
        except (KeyError, TypeError, ValueError, IndexError, AttributeError):
            confirmed = {}
        for staff, name in confirmed.items():
            labels.setdefault((staff, len(confirmed)), name)
            labels.setdefault(staff, name)
    return labels


def _normalized(name):
    return ' '.join(name.lower().split())


def _confirmed(pages, opening):
    """Fill only missing display labels already bound to a stable opening roster."""
    if not (pages[0]['score'].get('clockContextSource') or {}).get('partWords'):
        return {}
    count = pages[0]['score']['notes'][0]['staffCount']
    if not 3 <= count <= 16 or all(i in opening for i in range(count)):
        return {}
    keys, clefs, names = {}, {}, {}
    sightings = [0] * count
    for index, page in enumerate(pages):
        score = page['score']
        source = score.get('clockContextSource') or {}
        if (not source.get('partWords') or not score['measures']
                or any(k in source_row for source_row in (page, score)
                       for k in ('transpose', 'transpositions'))):
            return {}
        if index and (not _bound_source_adjacent(pages[index - 1], page)
                      or not written_successor(pages[index - 1], page)):
            return {}
        origin = source['origin']
        if (not origin['annotationRasterSha256'] or not origin['rasterSha256']
                or page['width'] != origin['width'] or page['height'] != origin['height']):
            return {}
        context = clock_context.bind_document(source, len(score['notes']), len(score['measures']),
                                              len(score.get('rests', [])), origin['documentSha256'],
                                              page['sourcePage'] - 1, origin['physicalPageCount'])
        systems, by_bar = defaultdict(list), defaultdict(list)
        seen = set()
        for word in context['partWords']:
            text = part_pitch._normalize(word['text']).replace('-', ' ')
            if (word['ordinal'] in seen or text in ('concert', 'sounding')
                    or any(term in text for term in ('concert pitch', 'concert score', 'sounding pitch',
                                                      'score in c', 'non transposing', 'nontransposing'))):
                return {}
            seen.add(word['ordinal'])
            if word['role'] != 'OUTSIDE_PART_SLOT':
                if word['system'] < 0 or word['role'] != 'PART_LABEL' or word['status'] != 'OBSERVATION':
                    return {}
                systems[word['system']].append(word)
        for note in score['notes']:
            staff, clef = note['staffIndex'], note['clefBottomDiatonic']
            if (note['staffCount'] != count or not 0 <= staff < count
                    or clef == -1 or clefs.setdefault(staff, clef) != clef):
                return {}
            by_bar[note['measureIndex']].append(note)
        start = 0
        for _, words in sorted(systems.items()):
            words.sort(key=lambda w: w['bounds']['top'])
            end = words[0]['measureAfterLast']
            if (len(words) != count or not start < end <= len(score['measures'])
                    or not part_pitch._anchored(words, score['measures'], by_bar, start, end)):
                return {}
            start = end
            for staff, word in enumerate(words):
                text = _normalized(word['text'])
                first, space, suffix = text.partition(' ')
                key = word['canonicalPart']
                if (not key or not _PART.fullmatch(text)
                        or _ALIASES.get(first, first) + space + suffix != key
                        or keys.setdefault(staff, key) != key):
                    return {}
                if text == key:
                    sightings[staff] += 1
                    names.setdefault(staff, word['text'].strip())
        if start != len(score['measures']):
            return {}
        for mark in score.get('expressiveEvents', []):
            if owns(mark) and (mark['staffCount'] != count or _normalized(
                    mark['evidence'][0]['printedText']) != keys.get(mark['staffIndex'])):
                return {}
    return names if min(sightings) >= 2 else {}
