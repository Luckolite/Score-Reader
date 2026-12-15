# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""MusicXML guitar gestures; bend changes are semitones, fractions included."""
from collections import defaultdict
from decimal import Decimal
import xml.etree.ElementTree as ET
from .guitar_effect import validate


_LINKS = {'hammer_on': 'hammer-on', 'pull_off': 'pull-off', 'slide': 'slide'}


def bind_links(events):
    # TabNotation encodes the signed difference (previous fret - current fret)
    # on the target. Require one matching release on this page and staff.
    for n in events:
        n.pop('fretStart', None)
        n.pop('fretStop', None)
    if not any((n.get('guitarEffect') or {}).get('type') in _LINKS for n in events):
        return
    releases = defaultdict(list)
    targets = []
    for n in events:
        if (n.get('grace') or n.get('durationFallback') or n.get('kind', 'PITCHED') != 'PITCHED'
                or n.get('glissando') or n.get('slide') or n.get('retainedArtificialHarmonic')
                or n.get('retainedCompoundOpenHarmonic')):
            continue
        effect = n.get('guitarEffect') or {}
        if effect.get('type') == 'dead':
            continue
        lane = n.get('staffIndex', 0), n.get('staffCount', 1)
        releases[lane, n['end'], n['midi']].append(n)
        if effect.get('type') in _LINKS and not n.get('tiedFromPrevious'):
            targets.append((n, lane))
    claims = defaultdict(list)
    for target, lane in targets:
        kind, delta, _ = validate(target['guitarEffect'])
        if not delta or kind == 'hammer_on' and delta > 0 or kind == 'pull_off' and delta < 0:
            continue
        previous = releases.get((lane, target['start'], target['midi'] + delta), ())
        fret = target.get('retainedTabFret')
        matches = [n for n in previous if (n.get('retainedTabFret') or (None,))[0] == (fret or (None,))[0]]
        if len(matches) == 1:
            claims[matches[0]['sourceIdentity']].append((matches[0], target, _LINKS[kind]))
    for owner, pairs in claims.items():
        if len(pairs) == 1:
            source, target, tag = pairs[0]
            source['fretStart'] = target['fretStop'] = tag, f'tab-{owner}'


def write_link(notation, edge, relation):
    tag, token = relation
    if tag == 'slide':
        ET.SubElement(notation, tag, {'type': edge, 'number': token, 'line-type': 'solid'})
        return
    technical = notation.find('technical')
    if technical is None:
        technical = ET.SubElement(notation, 'technical')
    symbol = ET.SubElement(technical, tag, type=edge, number=token)
    if edge == 'start':
        symbol.text = 'H' if tag == 'hammer-on' else 'P'


def write(notation, effect, *, linked=False):
    kind, delta, _ = validate(effect)
    bending = kind in ('bend', 'bend_release', 'whammy', 'whammy_release', 'pre_bend')
    if bending or kind in ('tap', 'harmonic') or effect.get('palmMute'):
        technical = notation.find('technical')
        if technical is None:
            technical = ET.SubElement(notation, 'technical')
        if effect.get('palmMute'):
            ET.SubElement(technical, 'other-technical').text = 'P.M.'
    if bending:
        bend = ET.SubElement(technical, 'bend', {'shape': 'curved'})
        ET.SubElement(bend, 'bend-alter').text = format(Decimal(str(delta)), 'f')
        if kind == 'pre_bend':
            ET.SubElement(bend, 'pre-bend')
        if kind.startswith('whammy'):
            ET.SubElement(bend, 'with-bar')
        if kind.endswith('_release'):
            release = ET.SubElement(technical, 'bend', {'shape': 'curved'})
            ET.SubElement(release, 'bend-alter').text = format(Decimal(str(-delta)), 'f')
            ET.SubElement(release, 'release')
            if kind.startswith('whammy'):
                ET.SubElement(release, 'with-bar')
    elif kind == 'tap':
        ET.SubElement(technical, 'tap').text = 'T'
    elif kind == 'harmonic':
        if notation.find('technical/harmonic') is None:
            ET.SubElement(technical, 'harmonic')
    elif kind.startswith('strum_'):
        # A downstroke crosses bass to treble; MusicXML's direction is sounding pitch order.
        roll = notation.find('arpeggiate')
        if roll is None:
            roll = ET.SubElement(notation, 'arpeggiate')
        roll.set('direction', 'up' if kind == 'strum_down' else 'down')
    elif kind != 'none' and not linked:
        description = kind
        if delta:
            description += f' ({delta:+g} semitones)'
        ET.SubElement(notation, 'other-notation', {'type': 'single'}).text = description
    if effect.get('vibrato'):
        ET.SubElement(notation, 'other-notation', {'type': 'single'}).text = 'vibrato'
