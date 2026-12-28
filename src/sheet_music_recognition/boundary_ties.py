# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Join two proved page-edge shoulders without guessing ties from equal pitches."""

import math
from collections import Counter

from .clef_export import LAYOUT
from .page_extent import terminal_page
from .tie_owners import releasing_links, sound_lanes, tie_pitch
from .navigation import _page_origin, arrangement_ranges, source_pages_adjacent
from .typed_events import event_kind, unique_event_indexes, validate_unpitched
from .semantic_wire import valid_boundary_ties as _valid_boundary_ties
from ._mixed_staff_layout import accompaniment_lane, braced_page_seam, physical_lane


def _compatible_boundary_ties(before, after):
    if not _valid_boundary_ties(before) or not _valid_boundary_ties(after):
        return False
    return ((before & ~15) == (after & ~15) if before & 16 and after & 16
            else not (before | after) & 16)


def _same_braced_hand(seam, previous, current, before, after):
    if seam != (previous['staffCount'], current['staffCount']):
        return False
    staff, count = physical_lane(previous)
    if (staff < count - 2 or current['staffIndex'] < current['staffCount'] - 2
            or accompaniment_lane(previous) != accompaniment_lane(current)):
        return False
    clef = 18 if staff == count - 1 else 30
    for event, page, edge in ((previous, before, -1), (current, after, 0)):
        measure = len(page['measureBeats']) - 1 if edge == -1 else 0
        owner = event.get('sourceNoteIndex')
        notes = page.get('score', {}).get('notes', ())
        if (event.get('measureIndex') != measure or type(owner) is not int or not 0 <= owner < len(notes)
                or notes[owner].get('clefBottomDiatonic') != clef
                or notes[owner].get('crossStaffBeam') or notes[owner].get('visualSize', 'FULL') != 'FULL'):
            return False
    return True


def _proved_harmonic(index, event, notes, pitch):
    """Only a complete stopped head can carry a derived touch through a key change."""
    from .harmonic_export import closed_artificial_spelling
    if (index >= len(notes) or type(event.get('sourceNoteIndex')) is not int
            or event['sourceNoteIndex'] != index or event.get('durationBeats') != 1
            or event.get('durationFallback') or 'openStringMidi' in event
            or event.get('printedHarmonicTouchAccidental') is not None
            or sum(event.get(role) is True for role in ('artificialHarmonicThird',
                   'artificialHarmonicFourth', 'artificialHarmonicFifth')) != 1):
        return False
    note = notes[index]
    bottom, step = note.get('clefBottomDiatonic'), note.get('staffStep')
    if (bottom not in LAYOUT or type(step) is not int or bottom + step != pitch
            or note.get('octaveShift') or note.get('openStringTouch') is not None):
        return False
    try:
        base, _, _ = closed_artificial_spelling(event, note, event.get('artificialHarmonicThird') is True)
    except ValueError:
        return False
    sign = note.get('writtenAccidental')
    return sign == 2 or sign == (3 if base[1] == 2 else base[1])


def _owned_pitch(index, event, notes):
    """Only trust a retained written head, never a guessed clef or a sound alias."""
    if (type(event.get('sourceNoteIndex')) is not int or event['sourceNoteIndex'] != index or event_kind(event) != 'PITCHED'
            or any(event.get(k) for k in ('clefInferred', 'durationFallback', 'grace',
                                           'guitarEffect', '_printedCapoSounding', 'ornament',
                                           'ornaments', 'glissando', 'tremoloBeats'))
            or event.get('boundaryTies', 0) & 16):
        return None
    source = notes[index]
    bottom = source.get('clefBottomDiatonic')
    step = source.get('staffStep')
    shift = source.get('octaveShift', 0)
    if (bottom not in LAYOUT or type(step) is not int or type(shift) is not int
            or event.get('clefBottomDiatonic', bottom) != bottom
            or event.get('octaveShift', 0) != shift
            or source.get('writtenAccidental') != 2
            or event_kind(source) != 'PITCHED'
            or any(k not in event or event[k] != source.get(k)
                   for k in ('measureIndex', 'staffCount', 'staffIndex', 'tiedFromPrevious'))):
        return None
    pitch = bottom + step + 7 * shift
    natural = (pitch // 7 + 1) * 12 + (0, 2, 4, 5, 7, 9, 11)[pitch % 7]
    if ('writtenMidi' in event or source.get('harmonicSemitones')) and not _proved_harmonic(
            index, event, notes, pitch):
        return None
    if (abs(event.get('writtenMidi', event['midi']) - natural) > 1 or event.get('boundaryPitch', pitch) != pitch
            or event.get('boundaryAccidental', 2) != 2):
        return None
    return pitch


def _carry_chain(original, notes, events, updated, seeds):
    """Follow existing same-pitch ties on this page after resolving an incoming alteration."""
    if len(notes) != len(original) or not any(e.get('tiedFromPrevious') for e in original):
        return
    rows = [dict(start=e['startBeat'], end=e['startBeat'] + e['durationBeats'],
                 lane=(e['staffCount'], e['staffIndex'], e.get('midi')),
                 tied=e.get('tiedFromPrevious'), eligible=event_kind(e) == 'PITCHED')
            for e in original]
    links = releasing_links(rows, lambda row: [(row['lane'], 1e-6)])
    successors = {earlier: current for current, earlier in links.items()}
    pending = {}
    for seed in seeds:
        pitch = original[seed]['boundaryPitch']
        if _owned_pitch(seed, original[seed], notes) != pitch:
            continue
        prior = seed
        while prior in successors:
            current = successors[prior]
            if (current in seeds or _owned_pitch(current, original[current], notes) != pitch
                    or original[current].get('writtenMidi') != original[seed].get('writtenMidi')
                    or original[current].get('harmonicTouchMidi') != original[seed].get('harmonicTouchMidi')):
                break
            pending[current] = seed
            prior = current
    if not pending:
        return
    # A second unison releasing on the new pitch makes ownership ambiguous.
    for i, row in enumerate(rows):
        row['lane'] = (*row['lane'][:2], events[pending.get(i, i)].get('midi'))
    moved = releasing_links(rows, lambda row: [(row['lane'], .125)])
    for current, seed in pending.items():
        prior = links[current]
        if moved.get(current) == prior and events[prior]['midi'] == events[seed]['midi']:
            events[current] = dict(events[current], midi=events[seed]['midi'])
            if 'writtenMidi' in events[seed]:
                events[current].update(writtenMidi=events[seed]['writtenMidi'],
                                       harmonicTouchMidi=events[seed]['harmonicTouchMidi'])
            updated[current] = dict(notes[current], writtenAccidental=updated[seed]['writtenAccidental'])



def _usable_endpoint(event):
    start, duration = event.get('startBeat'), event.get('durationBeats')
    sound = event.get('midi')
    written = event.get('writtenMidi', sound)
    return (type(start) in (int, float) and math.isfinite(start)
            and type(duration) in (int, float) and math.isfinite(duration) and duration > 0
            and type(sound) is int and 0 <= sound <= 127
            and type(written) is int and 0 <= written <= 127)


def _owns_written_head(event, number, notes):
    owner = event.get('sourceNoteIndex')
    if type(owner) is not int or not 0 <= owner < len(notes) or owner != number:
        return False
    source = notes[owner]
    return event_kind(source) == 'PITCHED' and all(
        k not in source or k not in event or source[k] == event[k]
        for k in ('measureIndex', 'staffCount', 'staffIndex', 'clefBottomDiatonic', 'octaveShift'))


def _owns_boundary(event, number, notes):
    """A stale event may not rewrite a different written head after a page edit."""
    if notes and not _owns_written_head(event, number, notes):
        return False
    source = notes[number] if notes else {}
    if event['boundaryTies'] & 16:
        return True  # Typed tablature has its own string, tuning and fret identity.
    pitch = event.get('boundaryPitch')
    if type(pitch) is not int or event.get('clefInferred'):
        return False
    bottom, step = source.get('clefBottomDiatonic'), source.get('staffStep')
    shift = source.get('octaveShift', 0)
    if bottom is not None and step is not None and (
            type(bottom) is not int or bottom not in LAYOUT or type(step) is not int or type(shift) is not int
            or bottom + step + 7 * shift != pitch):
        return False
    if event.get('_printedCapoSounding'):
        return True  # The capo resolver verifies its own shift and source identity.
    written = event.get('writtenMidi', event.get('midi'))
    natural = (pitch // 7 + 1) * 12 + (0, 2, 4, 5, 7, 9, 11)[pitch % 7]
    alter = written - natural
    if not -2 <= alter <= 2:
        return False
    expected = 3 if alter == 2 else alter
    source_sign = source.get('writtenAccidental', 2)
    edge_sign = event.get('boundaryAccidental', 2)
    for sign in (source_sign, edge_sign):
        if type(sign) is not int or sign not in (2, expected):
            return False
    return True


def _local_links(events):
    """A short on-page release can own a continuation even inside the seam tolerance."""
    rows = [dict(start=e['startBeat'], end=e['startBeat'] + e['durationBeats'],
                 lane=(e['staffCount'], e['staffIndex'], tie_pitch(e)),
                 tied=e.get('tiedFromPrevious'), eligible=event_kind(e) == 'PITCHED' and not e.get('grace'))
            for e in events]
    return releasing_links(rows, lambda row: sound_lanes(row, .125, .04))


def _indexed_shoulders(page, notes, owned):
    """Align a complete typed permutation privately. Never infer an owner by position."""
    events = page['events']
    indexes = unique_event_indexes(events)
    # A second event can claim a shoulder's source without advertising a tie itself.
    for owner in tuple(owned):
        if indexes.get(owner) != owner:
            owned.remove(owner)
    if len(indexes) != len(events) or len(events) != len(notes):
        return None
    ordered = []
    for owner, note in enumerate(notes):
        i = indexes.get(owner)
        if i is None:
            return None
        event = events[i]
        if (event_kind(event) != event_kind(note)
                or any(type(event.get(k)) is not int or type(note.get(k)) is not int or event[k] != note[k]
                       for k in ('measureIndex', 'staffIndex', 'staffCount'))
                or not 0 <= event['staffIndex'] < event['staffCount']
                or not 0 <= event['measureIndex'] < len(page.get('measureBeats', ()))
                or 'boundaryTies' in note and event.get('boundaryTies', 0) != note['boundaryTies']):
            return None
        ordered.append(event)
    for owner, event in enumerate(ordered):
        if event.get('boundaryTies') and _usable_endpoint(event) and _owns_boundary(event, owner, notes):
            owned.add(owner)
    return dict(page, events=ordered)


def _anchored_braced_release(before, after, matches, seam):
    """Use a retained spatial-clock candidate only for a complete, proved hand at this seam."""
    if seam is None or not matches:
        return before
    events = before['events']
    notes = before.get('score', {}).get('notes', ())
    spans = before.get('measureBeats', ())
    total = before['totalBeats']
    if not spans or not math.isclose(sum(spans), total, abs_tol=1e-7):
        return before
    last, span = len(spans) - 1, spans[-1]
    origin = total - span
    changed = {}
    for current, earlier in matches:
        source = events[earlier]
        source_anchor = source.get('bracedClosingAttack')
        if not isinstance(source_anchor, dict) or not _same_braced_hand(
                seam, source, after['events'][current], before, after):
            continue
        if not _owns_written_head(source, earlier, notes):
            continue
        column = notes[earlier].get('positionInMeasure')
        if type(column) not in (int, float) or not .65 <= column <= 1:
            continue
        chord = {}
        for i, event in enumerate(events):
            if event.get('measureIndex') != last or physical_lane(event) != physical_lane(source):
                continue
            if not _owns_written_head(event, i, notes):
                return before
            position = notes[i].get('positionInMeasure')
            if (type(position) not in (int, float) or not math.isfinite(position)
                    or position > column + .018):
                return before
            if position < column - .018:
                continue
            anchor = event.get('bracedClosingAttack')
            placement = event.get('writtenPlacement')
            if not isinstance(anchor, dict) or event.get('durationFallback') is not False:
                return before
            onset, target, length = (anchor.get(key) for key in ('sourceOnsetBeats', 'onsetBeats', 'durationBeats'))
            if (not all(type(value) in (int, float) and math.isfinite(value) for value in (onset, target, length))
                    or target != source_anchor.get('onsetBeats') or length != source_anchor.get('durationBeats')
                    or length <= 0 or target < 0 or abs(target + length - span) > 1e-7
                    or not .0001 < onset - target <= min(.5, .5 * length) + .0001
                    or event.get('startBeat') != origin + onset or event.get('durationBeats') != length):
                return before
            if anchor.get('retainedWritten') is True:
                if (not isinstance(placement, dict) or placement.get('principalIndex') != -1
                        or placement.get('onsetBeats') != onset or placement.get('durationBeats') != length):
                    return before
            elif anchor.get('retainedWritten') is False and 'writtenPlacement' not in event:
                placement = dict(principalIndex=-1, ordinal=-1, afterGrace=False, stealPercent=0, durationBeats=length)
            else:
                return before
            chord[i] = dict(event, startBeat=origin + target,
                            writtenPlacement=dict(placement, onsetBeats=target))
        if earlier not in chord:
            return before
        changed.update(chord)
    if not changed:
        return before
    updated = [changed.get(i, event) for i, event in enumerate(events)]
    if (any(not _usable_endpoint(event) or event['startBeat'] + event['durationBeats'] > total + .0001
            for event in updated)
            or any(abs(updated[i]['startBeat'] + updated[i]['durationBeats'] - total) > .04
                   for _, i in matches)):
        return before
    # Reject an alternate shoulder that could become eligible at the corrected boundary.
    for i, event in enumerate(updated):
        if i in changed or not event.get('boundaryTies', 0) & 12:
            continue
        if any(physical_lane(event) == physical_lane(updated[j])
               and event.get('boundaryPitch') == updated[j].get('boundaryPitch') for _, j in matches):
            return before
    return dict(before, events=updated)


def resolve_boundary_ties(document, *, align_braced_clock=False):
    from .part_pitch import intervals
    pages = list(document["pages"])
    eligible = []
    regrouped = []
    for position, page in enumerate(pages):
        owned = set()
        shoulder = False
        eligible.append(owned)
        notes = page.get('score', {}).get('notes', ())
        for number, event in enumerate(page['events']):
            validate_unpitched(event)
            flags = event.get('boundaryTies', 0)
            if type(flags) is int and flags == 0:
                continue
            if not _valid_boundary_ties(flags):
                raise ValueError('Invalid boundary tie identity')
            shoulder = True
            if _usable_endpoint(event) and _owns_boundary(event, number, notes):
                owned.add(number)
        if shoulder and notes and any(e.get('sourceNoteIndex', i) != i for i, e in enumerate(page['events'])):
            aligned = _indexed_shoulders(page, notes, owned)
            if aligned is not None:
                regrouped.append((position, page, aligned))
                pages[position] = aligned

    numbered = any(page.get('score', {}).get('firstMeasureNumber', 0) > 0 for page in pages[1:])
    restarts = None
    for index, after in enumerate(pages):
        before = pages[index - 1] if index else None
        total = before.get('totalBeats') if before is not None else None
        contiguous = index > 0 and source_pages_adjacent(before, after)
        adjacent = contiguous and type(total) in (int, float) and math.isfinite(total) and total > 0
        events = after["events"]
        stale = set()
        legacy = set()
        candidates = {}
        claims = Counter()
        outgoing = None
        braced_seam = None
        extended_owners = None
        for number, current in enumerate(events):
            if event_kind(current) == 'UNPITCHED':
                continue
            incoming = current.get("boundaryTies", 0) & 3
            if not incoming:
                # Legacy decoded pages can retain an incoming tie without its shoulder bits.
                # An omitted page or a confirmed movement boundary cannot own that attack.
                if (index and current.get('tiedFromPrevious') and _usable_endpoint(current)
                        and 0 <= current['startBeat'] <= .125 and (not contiguous or numbered)):
                    if contiguous and 'sourcePage' not in after:
                        physical = _page_origin(after).get('physicalPageIndex')
                        if type(physical) is not int or physical < 0:
                            continue  # Bare numbers cannot disprove an explicit legacy tie.
                    legacy.add(number)
                continue
            if current.get('tiedFromPrevious'):
                stale.add(number)
            if not adjacent or not _usable_endpoint(current) or abs(current["startBeat"]) > .04:
                continue
            if outgoing is None:
                # Match at the same boundary as the written and performed clocks.
                # Keep the source page and its nominal measure lengths untouched.
                adjusted = terminal_page(before)
                if adjusted is not before:
                    total = adjusted['totalBeats']
                    extended_owners = unique_event_indexes(before['events'])
                before_parts, after_parts = intervals(before), intervals(after)
                braced_seam = braced_page_seam(before, after)
                outgoing = [(i, event) for i, event in enumerate(before["events"])
                            if event.get("boundaryTies", 0) & 12 and _usable_endpoint(event)]
            current_ties = current["boundaryTies"]
            tab_typed = bool(current_ties & 16)
            for previous_index, previous in outgoing:
                previous_ties = previous["boundaryTies"]
                if not ((previous_ties >> 2) & incoming):
                    continue
                if not _compatible_boundary_ties(previous_ties, current_ties):
                    continue
                if (not tab_typed and (previous.get("boundaryPitch") is None
                        or previous["boundaryPitch"] != current.get("boundaryPitch"))
                        or physical_lane(previous) != physical_lane(current)
                        and (tab_typed or not _same_braced_hand(braced_seam, previous, current, before, after))
                        or before_parts.get((previous.get('measureIndex'), previous['staffIndex']))
                        != after_parts.get((current.get('measureIndex'), current['staffIndex']))
                        or abs(previous["startBeat"] + previous["durationBeats"] - total) > .04):
                    continue
                previous_offset = previous["midi"] - previous.get("writtenMidi", previous["midi"])
                current_offset = current["midi"] - current.get("writtenMidi", current["midi"])
                if not tab_typed and previous_offset != current_offset:
                    continue
                # An unmarked continuation keeps the tied pitch across a bar/key change.
                capo_pitch = current.get("_printedCapoSounding") or previous.get("_printedCapoSounding")
                if (tab_typed or capo_pitch or current.get("boundaryAccidental") != 2) and previous["midi"] != current["midi"]:
                    continue
                if previous['midi'] != current['midi'] and (
                        'harmonicTouchMidi' in previous or 'harmonicTouchMidi' in current):
                    pitch = previous['boundaryPitch']
                    notes = after.get('score', {}).get('notes', ())
                    if (not _proved_harmonic(previous_index, previous, before.get('score', {}).get('notes', ()), pitch)
                            or not _proved_harmonic(number, current, notes, pitch)
                            or notes[number].get('writtenAccidental') != 2):
                        continue
                # A detached continuation can still release into the next page.
                # Do not overwrite a retained accidental with a different attack.
                if (number in eligible[index] and previous['midi'] != current['midi']
                        and after.get('score', {}).get('notes')
                        and after['score']['notes'][number].get('writtenAccidental', 2) != 2):
                    continue
                candidates.setdefault(number, []).append(previous_index)
                claims[previous_index] += 1
        # Even a stale claimant makes the match ambiguous. Check ownership only
        # after counting every physical shoulder at the release and attack.
        matches = [(number, owners[0]) for number, owners in candidates.items()
                   if len(owners) == 1 and claims[owners[0]] == 1
                   and number in eligible[index] and owners[0] in eligible[index - 1]
                   and (extended_owners is None or extended_owners.get(owners[0]) == owners[0])]
        if numbered and (matches or (legacy and contiguous)):
            if restarts is None:
                restarts = {part['firstPage'] for part in arrangement_ranges(pages)}
            if index in restarts:
                matches = []
        if align_braced_clock and matches:
            anchored = _anchored_braced_release(before, after, matches, braced_seam)
            if anchored is not before:
                pages[index - 1] = before = anchored
        if legacy and (not contiguous or (restarts and index in restarts)):
            if any(events[i]['startBeat'] > 0 for i in legacy):
                legacy.difference_update(_local_links(events))
            stale.update(legacy)
        stale.difference_update(number for number, _ in matches)
        if not matches and not stale:
            continue

        events = list(events)
        score = dict(after.get("score", {}))
        score_notes = list(score.get("notes", []))
        # A caller can re-export a page selection from an already resolved document.
        # Keep the carried pitch but require the incoming tie to prove its owner again.
        for number in stale:
            events[number] = dict(events[number], tiedFromPrevious=False)
            owner = events[number].get('sourceNoteIndex')
            if ((number in eligible[index] or number in legacy)
                    and _owns_written_head(events[number], number, score_notes)):
                score_notes[owner] = dict(score_notes[owner], tiedFromPrevious=False)
        seeds = set()
        for number, previous_index in matches:
            current = events[number]
            previous = before["events"][previous_index]
            written = previous.get("writtenMidi", previous["midi"])
            events[number] = dict(current, tiedFromPrevious=True, midi=previous["midi"])
            if "writtenMidi" in current and not current.get("boundaryTies", 0) & 16:
                events[number]["writtenMidi"] = written
                if current["midi"] != previous["midi"] and "harmonicTouchMidi" in current:
                    events[number]["harmonicTouchMidi"] = previous["harmonicTouchMidi"]
            note_index = current.get("sourceNoteIndex", -1)
            if type(note_index) is int and 0 <= note_index < len(score_notes):
                score_notes[note_index] = dict(score_notes[note_index], tiedFromPrevious=True)
                if not current.get("boundaryTies", 0) & 16 and not current.get("_printedCapoSounding"):
                    pitch = previous["boundaryPitch"]
                    natural = (pitch // 7 + 1) * 12 + (0, 2, 4, 5, 7, 9, 11)[pitch % 7]
                    accidental = written - natural
                    score_notes[note_index]["writtenAccidental"] = 3 if accidental == 2 else accidental
                    if current["midi"] != previous["midi"] and note_index == number:
                        seeds.add(number)
        if seeds:
            _carry_chain(after['events'], score['notes'], events, score_notes, seeds)
        if "notes" in score:
            score["notes"] = score_notes
        pages[index] = dict(after, events=events, score=score)
    for position, original, aligned in regrouped:
        page = pages[position]
        if page is aligned:
            pages[position] = original
        else:
            events = [page['events'][e['sourceNoteIndex']] for e in original['events']]
            pages[position] = dict(page, events=events)
    return dict(document, pages=pages)
