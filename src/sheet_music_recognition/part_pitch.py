# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Source-owned instrument intervals. No assumption survives a page or system boundary."""
from collections import defaultdict
import hashlib
import xml.etree.ElementTree as ET

from . import clock_context
from .spelling_export import ACCIDENTAL_NAMES

_EXPLICIT = {
    'clarinet in bb': (-1, -2), 'trumpet in bb': (-1, -2), 'clarinet in a': (-2, -3),
    'horn in f': (-4, -7), 'french horn in f': (-4, -7),
    'alto sax in eb': (-5, -9), 'alto saxophone in eb': (-5, -9),
    'tenor sax in bb': (-8, -14), 'tenor saxophone in bb': (-8, -14),
}


def _normalize(text):
    text = ' '.join(text.lower().replace('\u266d', 'b').replace('\u2011', '-').split())
    return text.replace('-flat', 'b').replace(' flat', 'b')


def _anchored(words, bars, notes, start, end, rests=None, silent=None):
    count = len(words)
    first = bars[start]
    top, bottom = first['top'], first['bottom']
    previous = -1
    if count > 32 or top >= bottom:
        return False
    for word in words:
        box = word['bounds']
        if (word['firstMeasure'] != start or word['measureAfterLast'] != end
                or word['sampledMembers'] < 8 or not word['sampledSha256']
                or word['status'] in ('CONTRARY', 'UNREAD', 'UNSUPPORTED')
                or not 0 <= box['left'] < box['right'] <= first['left']
                or not previous < box['top'] < box['bottom']
                or not top <= (box['top'] + box['bottom']) / 2 <= bottom
                or hashlib.sha256(word['text'].encode()).hexdigest() != word['textSha256']):
            return False
        previous = box['bottom']
    heights = [[] for _ in words]
    for index in range(start, end):
        if bars[index]['top'] != top or bars[index]['bottom'] != bottom:
            return False
        for note in notes[index]:
            if note['staffCount'] != count or not 0 <= note['staffIndex'] < count:
                return False
            if note.get('kind', 'PITCHED') == 'PITCHED':
                heights[note['staffIndex']].append(note['pageY'])

    def aligned(middle, word):
        box = word['bounds']
        distance = abs(middle - (box['top'] + box['bottom']) / 2)
        if distance > (bottom - top) * .45 / count:
            return False
        for other in words:
            rival = other['bounds']
            if other is not word and abs(middle - (rival['top'] + rival['bottom']) / 2) <= 2 * distance:
                return False
        return True

    for staff, (lane, word) in enumerate(zip(heights, words)):
        if not lane and rests and silent is not None:
            # A silent neighbor can corroborate layout, never an interval or a sparse pitch lane.
            for m in range(start, end):
                if any(n['staffIndex'] == staff for n in notes[m]):
                    return False
                owner = None
                for rest in rests.get(m, ()):
                    if rest['staffCount'] != count or not 0 <= rest['staffIndex'] < count:
                        return False
                    if rest['staffIndex'] != staff:
                        continue
                    if owner is not None or rest.get('kind') != 'FULL_MEASURE':
                        return False
                    owner = rest
                if (owner is None or owner.get('durationBeats') != 4
                        or not 0 < owner['positionInMeasure'] < 1
                        or not 0 < owner.get('pageHeight', owner.get('staffHeight', 0)) < (bottom-top) / count
                        or type(owner.get('pageY')) not in (int, float) or not top <= owner['pageY'] <= bottom
                        or not aligned(owner['pageY'], word)):
                    return False
            silent.add(staff)
        elif len(lane) < 3 or not aligned(sorted(lane)[len(lane)//2], word):
            return False
    return True


def intervals(page):
    score = page.get('score') or {}
    source = score.get('clockContextSource') or {}
    if (not source.get('partWords')
            or any(k in obj for obj in (page, score) for k in ('transpose', 'transpositions'))):
        return {}
    try:
        bars = score['measures']
        notes = score['notes']
        origin = source['origin']
        if (not origin['annotationRasterSha256'] or not origin['rasterSha256']
                or not origin['documentSha256'] or origin['physicalPageIndex'] < 0
                or page.get('sourcePage') != origin['physicalPageIndex'] + 1
                or page.get('width') != origin['width'] or page.get('height') != origin['height']):
            return {}
        context = clock_context.bind_document(source, len(notes), len(bars), len(score.get('rests', [])),
                                              origin['documentSha256'], page['sourcePage'] - 1,
                                              origin['physicalPageCount'])
        systems = defaultdict(list)
        seen = set()
        for word in context['partWords']:
            text = _normalize(word['text']).replace('-', ' ')
            if (word['ordinal'] in seen or text in ('concert', 'sounding')
                    or any(x in text for x in ('concert pitch', 'concert score', 'sounding pitch',
                                               'score in c', 'non transposing', 'nontransposing'))):
                return {}
            seen.add(word['ordinal'])
            if word['role'] != 'OUTSIDE_PART_SLOT':
                if word['system'] < 0:
                    return {}
                systems[word['system']].append(word)
        by_bar = defaultdict(list)
        for note in notes:
            by_bar[note['measureIndex']].append(note)
        rests = defaultdict(list)
        for rest in score.get('rests', ()):
            rests[rest['measureIndex']].append(rest)
        result = {}
        limit = 0
        for _, words in sorted(systems.items()):
            words.sort(key=lambda w: w['bounds']['top'])
            start, end = words[0]['firstMeasure'], words[0]['measureAfterLast']
            if not limit <= start < end <= len(bars):
                return {}
            limit = end
            silent = set()
            if _anchored(words, bars, by_bar, start, end, rests, silent):
                for staff, word in enumerate(words):
                    if staff in silent:
                        continue
                    interval = _EXPLICIT.get(_normalize(word['text']))
                    if interval:
                        for i in range(start, end):
                            result[i, staff] = interval
        # Each written bar can carry just one interval per staff. A missing
        # second qualifier is not permission to inherit the preceding one.
        seams = set(page.get('printedMeasureContinuations', ()))
        seams.update(row['secondMeasureIndex'] for row in score.get('printedMeasureContinuations', ()))
        if seams and result:
            by_measure = defaultdict(dict)
            for (bar, staff), value in result.items():
                by_measure[bar][staff] = value
            for second in seams:
                if second - 1 in seams:
                    continue
                first = second - 1
                end = second + 1
                while end in seams:
                    end += 1
                staffs = {s for bar in range(first, end) for s in by_measure[bar]}
                for staff in staffs:
                    if len({by_measure[bar].get(staff) for bar in range(first, end)}) > 1:
                        for bar in range(first, end):
                            result.pop((bar, staff), None)
        pair = page.get('printedGrandStaff')
        if pair:
            for i in range(len(bars)):
                for key in ('upperStaffIndex', 'lowerStaffIndex'):
                    result.pop((i, pair[key]), None)
        return result
    except (ValueError, KeyError, TypeError, IndexError):
        return {}


def sounding(document):
    """Run after written tie and ornament resolution, before occurrence expansion."""
    pages = []
    for page in document['pages']:
        values = intervals(page)
        if not values:
            pages.append(page)
            continue
        events = []
        for note in page['events']:
            delta = values.get((note['measureIndex'], note['staffIndex']), (0, 0))[1]
            if delta and note.get('kind', 'PITCHED') == 'PITCHED':
                note = dict(note)
                # An instrument change can make distinct written heads sound alike.
                # Keep tie ownership through navigation, including harmonic bases.
                note.setdefault('writtenMidi', note['midi'])
                for field in ('midi', '_trillUpperMidi'):
                    if note.get(field) is not None:
                        note[field] = max(0, min(127, note[field] + delta))
                for field, key in (('glissando', 'targetMidi'), ('_continuousSlide', 'sourceMidi')):
                    if note.get(field):
                        note[field] = {**note[field], key: max(0, min(127, note[field][key] + delta))}
            events.append(note)
        pages.append(dict(page, events=events))
    return dict(document, pages=pages)


_LETTERS = 'CDEFGAB'
_NATURAL = (0, 2, 4, 5, 7, 9, 11)
_SIGN = {'flat': -1, 'natural': 0, 'sharp': 1}
_SIDES = {'above': 1, 'below': -1}


def _alteration(letter, alter, steps, semitones):
    """Transpose a spelled pitch, including B/C crossings at either neighbor."""
    source_octave, before = divmod(letter, 7)
    target_octave, after = divmod(letter + steps, 7)
    return alter + _NATURAL[before] - _NATURAL[after] + semitones + 12 * (source_octave - target_octave)


def _concert(note, steps, semitones, wrapped_key, pending):
    pitch = note.find('pitch')
    if pitch is None:
        return
    old = _LETTERS.index(pitch.findtext('step'))
    octaves, new = divmod(old + steps, 7)
    alter = _alteration(old, int(pitch.findtext('alter', '0')), steps, semitones)
    pitch.find('step').text = _LETTERS[new]
    pitch.find('octave').text = str(int(pitch.findtext('octave')) + octaves)
    changed = pitch.find('alter')
    if changed is None and alter:
        changed = ET.Element('alter')
        pitch.insert(1, changed)
    if changed is not None:
        changed.text = str(alter)
    mark = note.find('accidental')
    if mark is not None:
        note.remove(mark)
    notation = note.find('notations')
    if notation is None:
        return
    for group in notation.findall('ornaments'):
        explicit = set()
        for mark in group.findall('accidental-mark'):
            side = mark.get('placement')
            explicit.add(side)
            if side in _SIDES and mark.text in _SIGN:
                value = _alteration(old + _SIDES[side], _SIGN[mark.text], steps, semitones)
                mark.text = ACCIDENTAL_NAMES[value]
        if wrapped_key is None or not explicit.issubset(_SIDES):
            continue
        # The key was respelled to fit seven signs. A neighbor formerly
        # implicit in the source key may now need an explicit sign.
        for i, symbol in enumerate(group):
            if symbol.tag in ('trill-mark', 'inverted-mordent'):
                sides = ('above',)
            elif symbol.tag == 'mordent':
                sides = ('below',)
            elif symbol.tag in ('turn', 'inverted-turn', 'delayed-turn', 'delayed-inverted-turn'):
                sides = ('above', 'below')
            else:
                continue
            for side in sides:
                if side in explicit:
                    continue
                delta = _SIDES[side]
                neighbor = old + delta
                value = _alteration(neighbor, wrapped_key.get(_LETTERS[neighbor % 7], 0), steps, semitones)
                pending.setdefault(note, []).append((group, i + 1, side, delta, value))


def notation(root, bars, pages, written, source_marks, *, maps=None, accompaniment=()):
    if root.find('.//transpose') is not None:
        return
    if maps is None:
        maps = [intervals(page) for page in pages]
    if not any(maps):
        return
    pending = {}
    # The original map still belongs to the physical notes and their written ties.
    # Project intervals and evidence into the same lanes as the exported notes.
    if accompaniment:
        from ._mixed_staff_layout import accompaniment_lane
        from .staff_layout import accompaniment_counts
        maps = list(maps)
        for i in accompaniment:
            if maps[i]:
                counts = accompaniment_counts(pages[i])
                maps[i] = {(bar, accompaniment_lane(dict(staffIndex=staff, staffCount=counts[bar]))[0]): interval
                           for (bar, staff), interval in maps[i].items()}
    owners = None
    for part in root.findall('part'):
        identity, _, width = part.get('id', '').partition('C')
        if not identity.startswith('P') or not identity[1:].isdigit():
            continue
        staff = int(identity[1:]) - 1
        count = int(width) if width.isdigit() else None
        if count is not None and owners is None:
            # Equal staff indices from different rosters can be distinct XML parts.
            from ._mixed_staff_layout import accompaniment_lane, physical_lane
            owners = []
            for i, (page, mapping) in enumerate(zip(pages, maps)):
                lane = accompaniment_lane if i in accompaniment else physical_lane
                owners.append({(note['measureIndex'], *lane(note))
                               for note in page['score']['notes']} if mapping else set())
        previous = (0, 0)
        for measure, bar in zip(part.findall('measure'), bars):
            page = bar['sourcePageIndex']
            key = bar['sourceBar'], staff
            interval = (maps[page].get(key, (0, 0))
                        if count is None or (*key, count) in owners[page] else (0, 0))
            steps, semitones = interval
            attributes = measure.find('attributes')
            if written and previous != interval:
                shift = ET.Element('transpose')
                position = next((i for i, item in enumerate(attributes)
                                 if item.tag in ('measure-style', 'directive')), len(attributes))
                attributes.insert(position, shift)
                octaves = -1 if semitones <= -12 else 0
                ET.SubElement(shift, 'diatonic').text = str(steps - 7*octaves)
                ET.SubElement(shift, 'chromatic').text = str(semitones - 12*octaves)
                if octaves:
                    ET.SubElement(shift, 'octave-change').text = str(octaves)
            elif not written and semitones:
                key = attributes.find('key/fifths')
                source_key = int(key.text)
                fifths = source_key + 7*semitones - 12*steps
                wrapped = None
                if abs(fifths) > 7:
                    order = 'FCGDAEB' if source_key > 0 else 'BEADGCF'
                    wrapped = dict.fromkeys(order[:abs(source_key)], 1 if source_key > 0 else -1)
                key.text = str(fifths if abs(fifths) <= 7 else (fifths + 6) % 12 - 6)
                for note in measure.findall('note'):
                    _concert(note, steps, semitones, wrapped, pending)
                    source_marks.discard(note)
            previous = interval
    return pending
