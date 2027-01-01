# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Binary record primitives common to all supported guide distributions."""

import math
import struct
from operator import itemgetter

if __package__:
    from .semantic_wire import GUIDE_NOTE_EXTENSIONS, GUIDE_NOTE_FIELDS
else:
    from semantic_wire import GUIDE_NOTE_EXTENSIONS, GUIDE_NOTE_FIELDS


def field(row, name):
    if name not in row:
        raise ValueError(f"Missing guide field: {name}")
    return row[name]


def _check_finite(values):
    for value in values:
        if isinstance(value, float) and not math.isfinite(value):
            raise ValueError("Non-finite guide value")


def pack(stream, format_code, *values):
    _check_finite(values)
    stream.write(struct.pack(">" + format_code, *values))


def write_rows(stream, rows, fields, maximum):
    if not isinstance(rows, list) or len(rows) > maximum:
        raise ValueError("Invalid guide record count")
    pack(stream, "i", len(rows))
    if not rows:
        return
    format_code = "".join(code for _, code in fields)
    field_names = tuple(name for name, _ in fields)
    select = itemgetter(*field_names) if len(field_names) > 1 else None
    encode = struct.Struct(">" + format_code).pack
    for row in rows:
        if not isinstance(row, dict):
            raise ValueError("Invalid guide record")
        if select is None or type(row) is not dict:
            pack(stream, format_code, *(field(row, name) for name in field_names))
            continue
        try:
            values = select(row)
        except KeyError as error:
            raise ValueError(f"Missing guide field: {error.args[0]}") from None
        _check_finite(values)
        stream.write(encode(*values))


def write_changes(stream, score, measure_count, guide_version):
    """Match the reader's key, tempo and meter ranges before writing a guide."""
    # Courtesy signatures may refer to the following page. Tempo belongs to a played bar.
    limit = measure_count + (1 if guide_version >= 287 and measure_count else 0)

    def checked(rows, boundary, *, per_measure=1):
        if not isinstance(rows, list) or len(rows) > boundary * per_measure:
            raise ValueError("Invalid guide change count")
        for row in rows:
            if (not isinstance(row, dict) or type(row.get("measureIndex")) is not int
                    or not 0 <= row["measureIndex"] < boundary):
                raise ValueError("Invalid change boundary for guide format")
            yield row

    keys = score["keyChanges"]
    for row in checked(keys, limit):
        fifths = row.get("fifths")
        if type(fifths) is not int or not -7 <= fifths <= 7:
            raise ValueError("Invalid key signature")
    write_rows(stream, keys, (("measureIndex", "i"), ("fifths", "i")), limit)

    tempos = score["tempoChanges"]
    for row in checked(tempos, measure_count, per_measure=2):
        position, bpm, unit = row.get("positionInMeasure"), row.get("bpm"), row.get("beatUnit")
        if (type(position) not in (int, float) or not 0 <= position <= 1
                or type(bpm) not in (int, float) or not 15 <= bpm <= 1600
                or type(unit) not in (int, float) or not 0 < unit <= 4):
            raise ValueError("Invalid tempo change")
    write_rows(stream, tempos, (("measureIndex", "i"), ("positionInMeasure", "f"),
                              ("bpm", "d"), ("beatUnit", "d")), measure_count * 2)

    meters = score["meterChanges"]
    for row in checked(meters, limit):
        n, d = row.get("numerator"), row.get("denominator")
        if (type(n) is not int or not 1 <= n <= 32
                or type(d) is not int or d not in (1, 2, 4, 8, 16, 32)):
            raise ValueError("Invalid time signature")
    write_rows(stream, meters, (("measureIndex", "i"), ("numerator", "i"), ("denominator", "i")), limit)


def note_fields(guide_version):
    """Select fields in the same order as the binary reader."""
    fields = GUIDE_NOTE_FIELDS
    for version, extra in GUIDE_NOTE_EXTENSIONS:
        if guide_version >= version:
            fields += extra
    return fields
