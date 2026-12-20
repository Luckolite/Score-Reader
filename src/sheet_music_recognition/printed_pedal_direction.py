# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Retain explicit printed pedal instructions independently of damper playback."""
from fractions import Fraction
import re

SOURCE = 'printed-pedal-direction-v1'
_OPEN = {'start', 'sostenuto'}
_TYPES = _OPEN | {'change', 'continue', 'discontinue', 'resume', 'stop'}


def _attributes(kind, number, line, sign, abbreviated):
    if (kind not in _TYPES or not 1 <= number <= 16 or not (line or sign)
            or (kind not in _OPEN and kind != 'stop' and not line)
            or (abbreviated and (not sign or kind not in _OPEN))):
        raise ValueError('Invalid printed pedal direction')
    attrs = dict(type=kind, number=str(number), line='yes' if line else 'no',
                 sign='yes' if sign else 'no')
    if abbreviated:
        attrs['abbreviated'] = 'yes'
    return attrs


def read(event):
    proof = event.get('evidence') or []
    if len(proof) != 1 or proof[0].get('sourceId') != SOURCE:
        return None
    match = re.fullmatch(r'([a-z]+):([0-9]{1,2}):([01]{3})', event.get('qualifierText') or '')
    if (not match or event.get('kind') != 'UNRESOLVED_DIRECTION' or event.get('scope') != 'PART'
            or event.get('start') is None or event.get('end') is not None
            or event.get('targetEventId') is not None
            or not 0 <= event['staffIndex'] < event['staffCount']
            or any(proof[0].get(k) != event[k] for k in ('staffIndex', 'staffCount'))):
        raise ValueError('Invalid pedal direction evidence')
    return _attributes(match[1], int(match[2]), *(flag == '1' for flag in match[3]))


def from_musicxml(part, measure_beats, *, page_index=0, staff_count=1):
    """Read one corresponding part on an already aligned page, using MusicXML divisions."""
    bars = part.findall('measure')
    if len(bars) != len(measure_beats) or part.tag != 'part' or page_index < 0 or staff_count < 1:
        raise ValueError('Pedal source must match the page measures')
    result = []
    divisions = None
    for m, bar in enumerate(bars):
        cursor = Fraction(0)
        for item in bar:
            if item.tag == 'attributes':
                if item.find('divisions') is not None:
                    divisions = Fraction(item.findtext('divisions'))
                if int(item.findtext('staves', str(staff_count))) != staff_count:
                    raise ValueError('Pedal source staff count mismatch')
            if item.tag in ('backup', 'forward', 'note'):
                if item.find('chord') is not None or item.find('grace') is not None:
                    continue
                if not divisions or divisions < 0:
                    raise ValueError('Missing musical divisions')
                length = Fraction(item.findtext('duration')) / divisions
                if length <= 0:
                    raise ValueError('Invalid duration')
                cursor += -length if item.tag == 'backup' else length
            if item.tag != 'direction':
                continue
            for pedal in item.findall('direction-type/pedal'):
                if not divisions or divisions < 0:
                    raise ValueError('Missing musical divisions')
                at = cursor + Fraction(item.findtext('offset', '0')) / divisions
                staff = int(item.findtext('staff', '1')) - 1
                if not 0 <= staff < staff_count or not 0 <= at <= measure_beats[m]:
                    raise ValueError('Pedal direction outside the source staff or bar')
                kind = pedal.get('type')
                number = int(pedal.get('number', '1'))
                line = pedal.get('line', 'no')
                sign = pedal.get('sign', 'no' if line == 'yes' else 'yes')
                flags = (line, sign, pedal.get('abbreviated', 'no'))
                if not all(flag in ('yes', 'no') for flag in flags):
                    raise ValueError('Invalid pedal attributes')
                bits = ''.join('1' if flag == 'yes' else '0' for flag in flags)
                _attributes(kind, number, *(flag == 'yes' for flag in flags))
                proof = dict(sourceId=SOURCE, pageIndex=page_index, visualX=0.0,
                             staffIndex=staff, staffCount=staff_count, printedText='')
                result.append(dict(eventId=f'{SOURCE}:{page_index}:{len(result)}',
                                   kind='UNRESOLVED_DIRECTION', scope='PART',
                                   start=dict(measureIndex=m, quarterBeatOffset=float(at)), end=None,
                                   staffIndex=staff, staffCount=staff_count, targetEventId=None,
                                   strength='UNSPECIFIED', qualifierText=f'{kind}:{number}:{bits}',
                                   evidence=[proof]))
    return result
