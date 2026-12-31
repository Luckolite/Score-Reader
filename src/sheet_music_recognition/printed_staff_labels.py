# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Opening part names from staff-aligned printed instrument captions."""

from collections import defaultdict
import re
from hashlib import sha256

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


def entrance_caption(page):
    """Display only. A literal caption above the first added staff cannot prove a roster."""
    try:
        score = page['score']
        source = score['clockContextSource']
        origin = source['origin']
        if (not origin['annotationRasterSha256'] or not origin['rasterSha256']
                or not origin['documentSha256'] or origin['physicalPageIndex'] != page['sourcePage'] - 1
                or not origin['width'] or not origin['height']):
            return None
        context = clock_context.bind_document(source, len(score['notes']), len(score['measures']),
                                              len(score.get('rests', [])), origin['documentSha256'],
                                              page['sourcePage'] - 1, origin['physicalPageCount'])
        captions = [w for w in context['partWords'] if w['canonicalPart']]
        if len(captions) != 1:
            return None
        word = captions[0]
        if (word['status'] != 'OBSERVATION' or word['role'] != 'OUTSIDE_PART_SLOT'
                or word['canonicalPart'] != 'voice' or word['text'].lower() != 'voice'
                or word['textSha256'] != sha256(word['text'].encode()).hexdigest()):
            return None
        from ._mixed_staff_layout import spread_boundary
        systems = page['printedSystemBraces']
        bar = next((b['firstMeasureIndex'] for b in systems if b['staffCount'] == 3), 0)
        if not bar or systems[0]['staffCount'] != 2:
            return None
        regions = score['measures']
        box = word['bounds']
        floor = box['bottom']
        width_px, height_px = origin['width'], origin['height']
        split = spread_boundary(page)
        if (page['width'], page['height']) != (width_px, height_px):
            # The caption detector saw a stacked raster. Test its original box in that
            # coordinate system and map the lower edge back for the physical-note check.
            layout = page['pageLayout']
            if split != bar or (width_px, height_px) != (layout['analysisWidth'], layout['analysisHeight']):
                return None
            leaf = layout['regions'][1]
            if leaf.get('plane') or leaf['turns'] or box['top'] < layout['division']:
                return None
            left, top = leaf['left'], leaf['top']
            if not (0 <= left < leaf['right'] <= 1 and 0 <= top < leaf['bottom'] <= 1):
                return None
            dx = leaf['right'] - left
            dy = (leaf['bottom'] - top) / (1 - layout['division'])
            regions = layout['analysisMeasureBoxes']
            opening = regions[bar]
            actual = score['measures'][bar]
            if (not (0 <= opening['left'] < opening['right'] <= 1
                     and layout['division'] <= opening['top'] < opening['bottom'] <= 1)
                    or any(abs(left + opening[k] * dx - actual[k]) > 1e-6 for k in ('left', 'right'))
                    or any(abs(top + (opening[k] - layout['division']) * dy - actual[k]) > 1e-6
                           for k in ('top', 'bottom'))):
                return None
            floor = top + (floor - layout['division']) * dy
            split = None
        first = regions[bar]
        height = box['bottom'] - box['top']
        if (height <= 0 or not box['left'] < box['right'] <= first['right']
                or abs(box['left'] - first['left']) * width_px > height * height_px
                or not -.75 * height <= first['top'] - box['bottom'] <= height
                or (box['top'] + height / 2 <= regions[bar-1]['bottom']
                    and (split != bar or box['left'] <= regions[bar-1]['right']))):
            return None
        pad = height * height_px / width_px
        for other in context['partWords']:
            q = other['bounds']
            if other is not word and (other['ordinal'] == word['ordinal']
                    or q['left'] < box['right'] + pad and q['right'] > box['left'] - pad
                    and q['bottom'] > box['top'] and q['top'] < box['bottom']):
                return None
        if any(n['pageY'] > floor for n in score['notes']
               if n['measureIndex'] == bar and n['staffCount'] == 3 and n['staffIndex'] == 0):
            return word['text']
    except (KeyError, TypeError, ValueError, IndexError, AttributeError):
        pass
    return None


def _normalized(name):
    return ' '.join(name.lower().split())


def upper_entry(pages):
    """Require a complete, repeated printed identity for every independent staff."""
    if not pages:
        return {}
    try:
        return _upper_entry(pages)
    except (KeyError, TypeError, ValueError, IndexError, AttributeError):
        return {}


def _upper_entry(pages):
    if not all(_entry_source(page) for page in pages):
        return {}
    if {n['staffCount'] for p in pages for n in p['score']['notes']} != {3, 4}:
        return {}
    names = _confirmed(pages, {}, entry=True)
    return names if len(set(map(_normalized, names.values()))) == 4 else {}


def _entry_source(page):
    score = page.get('score', {})
    notes = score.get('notes') or ()
    if (not notes or not (score.get('clockContextSource') or {}).get('partWords')
            or page.get('printedSystemBraces') or page.get('printedGrandStaff')
            or page.get('printedMeasureContinuations') or page.get('tablatureWarnings')
            or any((score.get(key) or {}).get(field) for key, field in (
                ('slurSource', 'spans'), ('slurSource', 'candidates'), ('tremoloSource', 'pairs')))
            or any(not owns(mark) and mark.get('scope') != 'SCORE' for mark in score.get('expressiveEvents', ()))
            or any(n.get('crossStaffBeam') or n.get('boundaryTies')
                   or n.get('kind', 'PITCHED') != 'PITCHED' for n in notes)
            or len(page['events']) != len(notes)):
        return False
    by_note = {}
    for event in page['events']:
        index = event['sourceNoteIndex']
        if type(index) is not int or index in by_note or not 0 <= index < len(notes):
            return False
        note = notes[index]
        if any(type(note[key]) is not int or type(event[key]) is not int or note[key] != event[key]
               for key in ('staffCount', 'staffIndex', 'measureIndex')):
            return False
        if not 0 <= note['measureIndex'] < len(score['measures']):
            return False
        if bool(event.get('tiedFromPrevious')) != bool(note.get('tiedFromPrevious')):
            return False
        by_note[index] = event
    return _local_ties(notes, by_note)


def _local_ties(notes, events):
    # A tie inside a single printed row cannot cross the roster change.
    def lane(n):
        return n['measureIndex'], n['staffCount'], n['staffIndex']

    rows = {lane(n): [] for n in notes if n.get('tiedFromPrevious')}
    if not rows:
        return True
    for i, note in enumerate(notes):
        if lane(note) in rows:
            rows[lane(note)].append(i)
    for row in rows.values():
        row.sort(key=lambda i: notes[i]['positionInMeasure'])
        for pos, i in enumerate(row):
            note = notes[i]
            if not note.get('tiedFromPrevious'):
                continue
            if not pos:
                return False
            j = row[pos - 1]
            prev = notes[j]
            if (not 0 <= prev['positionInMeasure'] < note['positionInMeasure'] <= 1
                    or pos > 1 and notes[row[pos-2]]['positionInMeasure'] == prev['positionInMeasure']
                    or pos+1 < len(row) and notes[row[pos+1]]['positionInMeasure'] == note['positionInMeasure']
                    or prev.get('followingRestBeats') or note.get('leadingRestBeats')
                    or any(note[k] != prev[k] for k in ('staffStep', 'clefBottomDiatonic',
                                                         'octaveShift', 'writtenAccidental'))
                    or events[i]['midi'] != events[j]['midi']
                    or not abs(events[j]['startBeat'] + events[j]['durationBeats'] - events[i]['startBeat']) < 1e-5):
                return False
    return True


def _entry_marks(score, counts):
    for kind in ('rests', 'dynamicChanges', 'techniqueChanges'):
        for mark in score.get(kind, ()):
            staff, count, bar = (mark[k] for k in ('staffIndex', 'staffCount', 'measureIndex'))
            if (any(type(x) is not int for x in (staff, count, bar)) or not 0 <= staff < count
                    or not 0 <= bar < len(counts) or counts[bar] != count):
                return False
            if kind == 'dynamicChanges':
                end = mark.get('endMeasureIndex', bar)
                if (mark.get('sharedStaffs') or mark.get('sectionReset') or type(end) is not int
                        or not bar <= end < len(counts) or counts[end] != count):
                    return False
    return True


def _confirmed(pages, opening, *, entry=False):
    """Verify repeated source names against their own system and staff anchors."""
    if not (pages[0]['score'].get('clockContextSource') or {}).get('partWords'):
        return {}
    from .staff_layout import starts_system_after
    count = 4 if entry else pages[0]['score']['notes'][0]['staffCount']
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
                      or not written_successor(pages[index - 1], page, require_numbers=entry)):
            return {}
        origin = source['origin']
        if (not origin['annotationRasterSha256'] or not origin['rasterSha256']
                or page['width'] != origin['width'] or page['height'] != origin['height']):
            return {}
        context = clock_context.bind_document(source, len(score['notes']), len(score['measures']),
                                              len(score.get('rests', [])), origin['documentSha256'],
                                              page['sourcePage'] - 1, origin['physicalPageCount'])
        systems, by_bar = defaultdict(list), defaultdict(list)
        silent_rows = defaultdict(list)
        if entry:
            for rest in score.get('rests', ()):
                silent_rows[rest['measureIndex']].append(rest)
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
            physical = note['staffCount']
            if entry and physical == 3:
                staff += 1
            if (physical != count and not (entry and physical == 3) or not 0 <= staff < count
                    or clef == -1 or clefs.setdefault(staff, clef) != clef):
                return {}
            by_bar[note['measureIndex']].append(note)
        start = 0
        counts = []
        for _, words in sorted(systems.items()):
            words.sort(key=lambda w: w['bounds']['top'])
            end = words[0]['measureAfterLast']
            if entry and start and (start >= len(score['measures']) or not starts_system_after(
                    score['measures'][start-1], score['measures'][start])):
                return {}
            if (entry and len(words) not in (3, 4)
                    or not entry and len(words) != count or not start < end <= len(score['measures'])
                    or not part_pitch._anchored(words, score['measures'], by_bar, start, end, silent_rows, set())):
                return {}
            if entry:
                counts.extend([len(words)] * (end - start))
            start = end
            for staff, word in enumerate(words):
                if entry:
                    staff += count - len(words)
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
        if start != len(score['measures']) or entry and not _entry_marks(score, counts):
            return {}
        for mark in score.get('expressiveEvents', []):
            if owns(mark) and (mark['staffCount'] != (counts[0] if entry else count) or _normalized(
                    mark['evidence'][0]['printedText']) != keys.get(mark['staffIndex'] + count - mark['staffCount'])):
                return {}
    return names if min(sightings) >= 2 and len(clefs) == count else {}
