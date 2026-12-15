# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Bound slide, glissando and trill-wave numbers by their paired endpoints in MusicXML document order."""


def assign(root, tag='slide'):
    """Replace internal relation tokens with number-level values 1..16.

    MusicXML overlap follows document order, including backups and voices. A
    stop may precede its start, so a token is live between its two occurrences,
    irrespective of endpoint type. Split-note placement is already complete.
    Validate and plan every part before mutating any node or writing the file.
    """
    planned = []
    for part in root.findall('part'):
        markers = list(part.iter(tag))
        pairs = {}
        for marker in markers:
            token = marker.get('number')
            kind = marker.get('type')
            if token is None or kind not in ('start', 'stop'):
                raise ValueError(f'{tag} needs an explicit paired endpoint identity')
            pairs.setdefault(token, []).append(kind)
        if any(sorted(kinds) != ['start', 'stop'] for kinds in pairs.values()):
            raise ValueError(f'{tag} needs exactly one start and one stop per identity')
        active = {}
        available = set(range(1, 17))
        for marker in markers:
            token = marker.get('number')
            if token in active:
                number = active.pop(token)
                available.add(number)
            else:
                if not available:
                    raise ValueError(f'More than 16 overlapping {tag} spans in MusicXML document order are unsupported')
                number = min(available)
                available.remove(number)
                active[token] = number
            planned.append((marker, number))
        if active:
            raise ValueError(f'{tag} has an unclosed endpoint identity')
    for marker, number in planned:
        marker.set('number', str(number))
