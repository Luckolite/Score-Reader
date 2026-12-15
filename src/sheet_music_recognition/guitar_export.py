# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""MusicXML guitar gestures; bend changes are semitones, fractions included."""
from decimal import Decimal
import xml.etree.ElementTree as ET
from .guitar_effect import validate


def write(notation, effect):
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
    elif kind != 'none':
        description = kind
        if delta:
            description += f' ({delta:+g} semitones)'
        ET.SubElement(notation, 'other-notation', {'type': 'single'}).text = description
    if effect.get('vibrato'):
        ET.SubElement(notation, 'other-notation', {'type': 'single'}).text = 'vibrato'
