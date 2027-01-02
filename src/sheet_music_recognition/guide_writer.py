# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Write a score result in the selected Android guide-cache wire format.

The encoded guide is derived data. The writer uses the default wire version
for this distribution unless the caller requests an explicit version.
"""

import io
import math
import os
import tempfile
from pathlib import Path
if __package__:
    from . import guide_layout_wire, guide_records, guide_writer_policy as policy, semantic_wire
else:
    import guide_layout_wire
    import guide_records
    import guide_writer_policy as policy
    import semantic_wire


RECOGNITION_REVISION = policy.RECOGNITION_REVISION
GUIDE_VERSION = policy.GUIDE_VERSION
SUPPORTED_GUIDE_VERSIONS = policy.SUPPORTED_GUIDE_VERSIONS
CAMERA_FRAME_VERSION = guide_layout_wire.CAMERA_FRAME_VERSION
CAMERA_CURVATURE_VERSION = guide_layout_wire.CAMERA_CURVATURE_VERSION
WRITTEN_SPAN_VERSION = guide_layout_wire.WRITTEN_SPAN_VERSION
CAMERA_CORNERS = guide_layout_wire.CAMERA_CORNERS
CAMERA_CURVATURE_COEFFICIENTS = guide_layout_wire.CAMERA_CURVATURE_COEFFICIENTS
camera_frame_bytes = guide_layout_wire.camera_frame_bytes
camera_curvature_bytes = guide_layout_wire.camera_curvature_bytes
MAX_GUIDE_BYTES = 128 * 1024 * 1024


_field = guide_records.field
_pack = guide_records.pack
_records = guide_records.write_rows
_change_records = guide_records.write_changes
_note_fields = guide_records.note_fields
_valid_boundary_ties = semantic_wire.valid_boundary_ties


def guide_staff_limit(policy, guide_version):
    """Return the negotiated checked staff bound, or None for the original unchecked layout."""
    if policy.EXTENDED_STAFF_VERSION is None:
        return None
    return (policy.MAX_PACKED_STAFF_COUNT if guide_version >= policy.EXTENDED_STAFF_VERSION
            else policy.LEGACY_GUIDE_STAFF_COUNT)


def _attack_key(row):
    return (row.get("measureIndex"), row.get("positionInMeasure"),
            row.get("staffIndex"), row.get("staffCount"))


def _validate_staff(row, limit):
    count, index = row.get("staffCount"), row.get("staffIndex")
    if type(count) is not int or type(index) is not int or not 1 <= count <= limit or not 0 <= index < count:
        raise ValueError(f"Guide format supports at most {limit} staves with valid staff indices")


def _normalize_notes(notes, guide_version, policy, staff_limit):
    """Validate note evidence and encode distribution-specific compatibility fields."""
    if not isinstance(notes, list) or any(not isinstance(row, dict)
            or not _valid_boundary_ties(row.get("boundaryTies", 0)) for row in notes):
        raise ValueError("Invalid boundary tie evidence")
    normalized_notes = []
    for row in notes:
        if staff_limit is not None:
            _validate_staff(row, staff_limit)
        if guide_version < 284 and row.get("boundaryTies", 0) & 16:
            raise ValueError("Typed tab tie identity requires guide284")
        actual = _field(row, "tupletDivisor")
        if actual == 9 and 9 in policy.TUPLET_DIVISORS:
            normal = row.get("tupletNormalNotes")
            if normal == 8 and guide_version < policy.NONUPLET_VERSION:
                raise ValueError("Printed nonuplets require guide321 and explicit 9:8 timing")
            if normal == 4 and guide_version < policy.NESTED_SEXTUPLET_VERSION:
                raise ValueError("Nested sextuplets require guide316 and explicit 9:4 timing")
            if normal not in (4, 8):
                raise ValueError("Nine-note tuplets require explicit 9:4 or 9:8 timing")
        if policy.HAS_OCTUPLETS and actual == 8 and guide_version < 312:
            raise ValueError("Printed octuplets require guide312")
        if type(actual) is int and actual in policy.EXPLICIT_NORMAL_DIVISORS:
            if guide_version < 288:
                raise ValueError("Compound tuplets require guide288")
            if "tupletNormalNotes" not in row:
                raise ValueError("Compound tuplets require an explicit normal count")
        default_normal = policy.DEFAULT_NORMAL_COUNTS.get(actual, 1)
        normal = row.get("tupletNormalNotes", default_normal)
        if (type(actual) is not int or actual not in policy.TUPLET_DIVISORS
                or type(normal) is not int or not 1 <= normal <= 16
                or actual == 1 and normal != 1 or actual == 35 and normal != 4):
            raise ValueError("Invalid tuplet ratio")
        if guide_version < 276 and normal != default_normal:
            raise ValueError("Explicit tuplet ratio requires guide276")
        clef = row.get("clefBottomDiatonic")
        if clef == 23 and row.get("kind", "PITCHED") != "PITCHED":
            raise ValueError("Choral treble requires a pitched note")
        if clef == 23 and (policy.CHORAL_TREBLE_VERSION is None or guide_version < policy.CHORAL_TREBLE_VERSION):
            shift = _field(row, "octaveShift")
            if type(shift) is not int or not -1 <= shift <= 2:
                raise ValueError("Choral treble and octave direction exceed the legacy guide range")
            clef = 30
            row = dict(row, clefBottomDiatonic=clef, octaveShift=shift - 1)
        if clef in (20, 26, 28) and guide_version < policy.MOVABLE_C_VERSION:
            raise ValueError("Extended C clefs require guide322")
        if type(clef) is not int or clef not in (-1, 18, 20, 22, 23, 24, 25, 26, 28, 30, 32, 37):
            raise ValueError("Invalid intrinsic clef")
        if guide_version < 290 and clef == 32:
            raise ValueError("Intrinsic two-octave bass clef requires guide290")
        if guide_version < 289 and row.get("clefBottomDiatonic") == 25:
            raise ValueError("Octave-bass clef requires guide289")
        stem = row.get("stemDirection", 0)
        if type(stem) is not int or stem not in (-1, 0, 1):
            raise ValueError("Invalid printed stem direction")
        if guide_version < 281 and (stem != 0 or row.get("clefBottomDiatonic") in (22, 24)):
            raise ValueError("Printed stem direction and C clefs require guide281")
        kind = row.get("kind", "PITCHED")
        if type(kind) is not str or kind not in ("PITCHED", "UNPITCHED"):
            raise ValueError("Invalid attack kind")
        if kind != "PITCHED" and row.get("boundaryTies", 0) & 16:
            raise ValueError("Unpitched tab tie identity")
        if guide_version < 282 and kind != "PITCHED":
            raise ValueError("Unpitched attacks require guide282")
        size = row.get("visualSize", "FULL")
        if type(size) is not str or size not in ("FULL", "CUE"):
            raise ValueError("Invalid note visual size")
        if guide_version < 293 and size != "FULL":
            raise ValueError("Cue visual size requires guide293")
        harmonic = row.get("harmonicSemitones", 0)
        if (type(harmonic) is not int or not 0 <= harmonic <= 36
                or harmonic and kind != "PITCHED"):
            raise ValueError("Invalid sounding harmonic offset")
        if guide_version < 300 and harmonic:
            raise ValueError("Sounding harmonic offsets require guide300")
        touch = row.get("openStringTouch")
        step, y, accidental = 127, 0, 0
        if touch is not None:
            if not isinstance(touch, dict) or kind != "PITCHED":
                raise ValueError("Invalid open-string touch owner")
            step, y, accidental = (touch.get("staffStep"), touch.get("pageY"),
                                   touch.get("writtenAccidental"))
            if (type(step) is not int or not -35 <= step <= 35
                    or type(y) not in (int, float) or not 0 <= y <= 1
                    or type(accidental) is not int or not -2 <= accidental <= 3):
                raise ValueError("Invalid open-string touch")
            same_head = (step, y, accidental) == (
                row.get("staffStep"), row.get("pageY"), row.get("writtenAccidental"))
            if same_head and guide_version < policy.SAME_HEAD_OPEN_STRING_TOUCH_GUIDE_VERSION:
                step, y, accidental = 127, 0, 0
            elif guide_version < 301:
                raise ValueError("Open-string touches require guide301")
        marks = row.get("articulations", 0)
        if (type(marks) is not int or not -(1 << 31) <= marks < (1 << 31)
                or marks < 0 and (marks == -1 or not marks & (1 << 15))):
            raise ValueError("Invalid grace slash ownership")
        if marks < 0 and (policy.GRACE_SLASH_VERSION is None or guide_version < policy.GRACE_SLASH_VERSION):
            marks &= (1 << 31) - 1
        normalized_notes.append(dict(row, articulations=marks, boundaryTies=row.get("boundaryTies", 0),
                                     tupletNormalNotes=normal, stemDirection=stem,
                                     kind=0 if kind == "PITCHED" else 1,
                                     visualSize=0 if size == "FULL" else 1,
                                     harmonicSemitones=harmonic, touchStep=step,
                                     touchY=y, touchAccidental=accidental))
    return normalized_notes


def encode(score, guide_version=GUIDE_VERSION):
    """Serialize the complete score object returned by the standalone reader."""
    return encode_for(score, guide_version, policy=policy)


def encode_for(score, guide_version, *, policy, write_tail=None):
    """Encode with the caller's wire rules and optional trailing layout records.

    Do not replace the package defaults when a host negotiates a newer format.
    A process can encode standalone and host guides concurrently.
    """
    if ((policy.HAS_LAYOUT_TAIL and not callable(write_tail))
            or (not policy.HAS_LAYOUT_TAIL and write_tail is not None)):
        raise ValueError("Guide policy and layout writer disagree")
    if guide_version not in policy.SUPPORTED_GUIDE_VERSIONS or not isinstance(score, dict):
        raise ValueError("Unsupported guide format")
    staff_limit = guide_staff_limit(policy, guide_version)
    accepted = score.get("acceptedCrossStaffGrace", False)
    if policy.CROSS_STAFF_GRACE_VERSION is not None:
        if type(accepted) is not bool:
            raise ValueError("Invalid accepted cross-staff grace flag")
        if accepted and guide_version < policy.CROSS_STAFF_GRACE_VERSION:
            raise ValueError("Accepted cross-staff grace timing requires guide323")
    output = io.BytesIO()
    _pack(output, "i", guide_version)
    measures = score["measures"]
    measure_fields = (("left", "f"), ("right", "f"), ("top", "f"), ("bottom", "f"))
    if guide_version >= 302:
        measure_fields += (("cadenceQuarterBeats", "B"),)
    if not isinstance(measures, list) or len(measures) > 10_000:
        raise ValueError("Invalid guide measure count")
    normalized_measures = []
    for row in measures:
        if not isinstance(row, dict):
            raise ValueError("Invalid guide measure")
        cadence = row.get("cadenceQuarterBeats", 0)
        if type(cadence) is not int or not 0 <= cadence <= 3:
            raise ValueError("Invalid printed cadence duration")
        if guide_version < 302 and cadence:
            raise ValueError("Printed cadences require guide302")
        if cadence > 2 and guide_version in policy.LIMITED_CADENCE_VERSIONS:
            raise ValueError("Three-beat printed cadences require guide304")
        normalized_measures.append(dict(row, cadenceQuarterBeats=cadence))
    _records(output, normalized_measures, measure_fields, 10_000)
    _pack(output, "i", _field(score, "firstMeasureNumber"))
    note_fields = _note_fields(guide_version)
    notes = score["notes"]
    normalized_notes = _normalize_notes(notes, guide_version, policy, staff_limit)
    _records(output, normalized_notes, note_fields, 250_000)
    _change_records(output, score, len(measures), guide_version)
    rest_fields = (("measureIndex", "i"),
        ("positionInMeasure", "f"), ("pageY", "f"), ("pageHeight", "f"),
        ("staffIndex", "i"), ("staffCount", "i"), ("durationBeats", "d"))
    if guide_version >= 283:
        rest_fields += (("kind", "B"),)
    rests = score["rests"]
    if not isinstance(rests, list) or any(not isinstance(row, dict) for row in rests):
        raise ValueError("Invalid rest records")
    normalized_rests = []
    for row in rests:
        kind = row.get("kind", "LITERAL")
        if type(kind) is not str or kind not in ("LITERAL", "FULL_MEASURE"):
            raise ValueError("Invalid rest kind")
        duration = _field(row, "durationBeats")
        if (type(duration) not in (int, float) or not math.isfinite(duration)
                or not 0 < duration <= 16):
            raise ValueError("Invalid rest duration")
        if kind == "FULL_MEASURE" and duration != 4:
            raise ValueError("Invalid full-measure rest glyph base")
        if guide_version < 283 and kind == "FULL_MEASURE":
            raise ValueError("Full-measure rest requires guide283")
        normalized_rests.append(dict(row, kind=0 if kind == "LITERAL" else 1))
    _records(output, normalized_rests, rest_fields, 250_000)
    techniques=score["techniqueChanges"]
    if (not isinstance(techniques,list) or any(not isinstance(row,dict)
            or type(row.get("technique")) is not int or not 0<=row["technique"]<=7 for row in techniques)):
        raise ValueError("Invalid playing technique")
    # Only bow directions need the exact source attack index.
    attacks = None
    for row in techniques:
        if row["technique"] not in (6, 7):
            continue
        if guide_version < 291:
            raise ValueError("Attack-local bow directions require guide291")
        if attacks is None:
            attacks = {_attack_key(note) for note in notes}
        if _attack_key(row) not in attacks:
            raise ValueError("Bow direction has no exact source attack")
    _records(output, techniques, (("measureIndex", "i"),
        ("positionInMeasure", "f"), ("staffIndex", "i"), ("staffCount", "i"),
        ("technique", "i")), len(measures) * 16 + (len(notes) if guide_version >= 291 else 0))
    dynamics = score["dynamicChanges"]
    if not isinstance(dynamics, list) or any(not isinstance(row, dict)
            or type(row.get("fixedTarget", False)) is not bool
            or type(row.get("sharedTiming", row.get("sharedStaffs", False))) is not bool for row in dynamics):
        raise ValueError("Invalid dynamic target")
    if staff_limit is not None:
        for row in dynamics:
            _validate_staff(row, staff_limit)
    dynamic_fields = (("measureIndex", "i"), ("positionInMeasure", "f"),
        ("staffIndex", "i"), ("staffCount", "i"), ("endMeasureIndex", "i"),
        ("endPosition", "f"), ("decibels", "f"), ("direction", "i"), ("sharedStaffs", "?"))
    if guide_version >= 261:
        dynamic_fields += (("fixedTarget", "?"), ("sharedTiming", "?"))
    dynamics_limit = 32 if staff_limit is None else 4 * staff_limit
    _records(output, [dict(row, fixedTarget=row.get("fixedTarget", False),
                          sharedTiming=row.get("sharedTiming", False) or row.get("sharedStaffs", False))
                      for row in dynamics], dynamic_fields, len(measures) * dynamics_limit)
    directions = score.get("playbackDirections", [])
    expressions = score.get("expressiveEvents", [])
    if not isinstance(directions,list) or not isinstance(expressions,list):
        raise ValueError("Invalid semantic record lists")
    if guide_version >= 263:
        if policy.LOWER_LEGACY_TEMPO and guide_version < semantic_wire.TEMPO_MARKING_VERSION:
            # Older guides can retain the words, staff and anchor as a generic direction.
            expressions = [
                dict(row, kind="UNRESOLVED_DIRECTION")
                if isinstance(row, dict) and row.get("kind") == "TEMPO_MARKING" else row
                for row in expressions
            ]
        output.write(semantic_wire.encode(directions, expressions, len(measures), guide_version))
    else:
        if guide_version==260 and directions:
            raise ValueError("Guide260 cannot preserve playback directions")
        if expressions or any(semantic_wire.direction(row,len(measures))['details'] != semantic_wire.DEFAULT_DETAILS
                              or row['kind'] > 3 for row in directions):
            raise ValueError("Legacy guide format would lose semantic records")
    if guide_version < 263 and (not isinstance(directions, list) or any(
            not isinstance(row, dict) or type(row.get("measureBoundary")) is not int
            or not 0 <= row["measureBoundary"] <= len(measures)
            or type(row.get("kind")) is not int or not 0 <= row["kind"] <= 3
            for row in directions)):
        raise ValueError("Invalid playback direction")
    if 261 <= guide_version < 263:
        _records(output, directions, (("measureBoundary", "i"), ("kind", "i")), (len(measures)+1)*4)
    if guide_version >= 285:
        if __package__:
            from . import slur_wire
        else:
            import slur_wire
        output.write(slur_wire.encode_source(score.get("slurSource"), len(score["notes"])))
    elif score.get("slurSource") is not None:
        if __package__:
            from . import slur_wire
        else:
            import slur_wire
        if not slur_wire.is_empty_source(score["slurSource"], len(score["notes"])):
            raise ValueError("Legacy guide format cannot preserve retained slur source")
    pickup = score.get("openingPickup", False)
    if type(pickup) is not bool:
        raise ValueError("Invalid opening pickup flag")
    if pickup and (not measures or score["firstMeasureNumber"] > 1):
        raise ValueError("Opening pickup conflicts with source geometry or numbering")
    if guide_version >= 286:
        _pack(output, "B", int(pickup))
    elif pickup:
        raise ValueError("Legacy guide format cannot preserve opening pickup proof")
    if __package__:
        from . import tremolo_wire
    else:
        import tremolo_wire
    tremolo = tremolo_wire.encode_source(score.get("tremoloSource"), len(score["notes"]), allow_clock_policies=guide_version >= 298)
    if guide_version >= 289:
        output.write(tremolo)
    elif tremolo != tremolo_wire.encode_source(None, len(score["notes"])):
        raise ValueError("Legacy guide format cannot preserve tremolo source")
    if __package__:
        from . import multi_rest_wire
    else:
        import multi_rest_wire
    groups = multi_rest_wire.checked_score(score)
    if guide_version >= 292:
        output.write(multi_rest_wire.encode_groups(groups, len(measures)))
    elif groups:
        raise ValueError("Legacy guide format cannot preserve printed rest groups")
    if __package__:
        from . import beam_source
    else:
        import beam_source
    if guide_version >= 297:
        output.write(beam_source.encode_source(
            score.get("beamSource"), len(notes), engraved_tuplets=guide_version >= 307))
    else:
        beam_source.require_legacy_compatible(score.get("beamSource"), len(notes))
    if __package__:
        from . import clock_context
    else:
        import clock_context
    context = score.get("clockContextSource")
    if context is None:
        context = clock_context.unavailable(len(notes), len(measures), len(score.get("rests", [])))
    if guide_version >= 299:
        output.write(clock_context.encode(context, len(notes), len(measures), len(score.get("rests", []))))
    else:
        clock_context.require_legacy_compatible(context, len(notes), len(measures), len(score.get("rests", [])))
    if policy.VALIDATE_LEGACY_EXTENSIONS or guide_version >= 303:
        if __package__:
            from . import measure_continuations
        else:
            import measure_continuations
        output.write(measure_continuations.encode(
            score.get("printedMeasureContinuations", []), normalized_measures, guide_version))
        accidentals = score.get("printedAccidentals", [])
        if not isinstance(accidentals, list) or len(accidentals) > len(notes):
            raise ValueError("Invalid printed accidental count")
        if guide_version < 305 and accidentals:
            raise ValueError("Printed accidentals require guide305")
        if guide_version >= 305:
            _pack(output, "i", len(accidentals))
            prior = -1
            for row in accidentals:
                owner = row.get("noteIndex") if isinstance(row, dict) else None
                accidental = row.get("accidental") if isinstance(row, dict) else None
                if (type(owner) is not int or not prior < owner < len(notes)
                        or type(accidental) is not int or accidental not in (-2, -1, 0, 1, 3)
                        or normalized_notes[owner]["kind"] != 0
                        or type(notes[owner].get("writtenAccidental")) is not int
                        or notes[owner]["writtenAccidental"] != accidental):
                    raise ValueError("Invalid printed accidental ownership")
                natural_prefix = row.get("naturalPrefix")
                if "naturalPrefix" in row and (
                        natural_prefix is not True or accidental not in policy.NATURAL_PREFIX_SIGNS):
                    raise ValueError(policy.NATURAL_PREFIX_ERROR)
                if natural_prefix and accidental == 1 and guide_version < 308:
                    raise ValueError("Natural-sharp requires guide308")
                # Legacy guides preserve the flat alteration without its cancellation prefix.
                sign = accidental
                if natural_prefix and accidental == 1:
                    sign = 4
                elif natural_prefix and guide_version >= policy.NATURAL_FLAT_WIRE_VERSION:
                    sign = 5
                _pack(output, "ib", owner, sign)
                prior = owner
        roman = score.get("pendingRomanStrings", [])
        if not isinstance(roman, list) or len(roman) > 2 * len(notes):
            raise ValueError("Invalid pending Roman count")
        if guide_version < 306 and roman:
            raise ValueError("Pending Roman strings require guide306")
        if guide_version >= 306:
            paired_placements = guide_version >= policy.PAIRED_ROMAN_PLACEMENTS_WIRE_VERSION
            projected = []
            prior = (-1, -1)
            for row in roman:
                if not isinstance(row, dict):
                    raise ValueError("Invalid pending Roman row")
                owner, number, placement = row.get("noteIndex"), row.get("number"), row.get("placement")
                side = int(placement == "BELOW")
                key = (owner, side)
                if (type(owner) is not int or not 0 <= owner < len(notes) or key <= prior
                        or type(number) is not int or not 1 <= number <= 4
                        or placement not in ("ABOVE", "BELOW")
                        or normalized_notes[owner]["kind"] != 0
                        or normalized_notes[owner]["visualSize"] != 0
                        or notes[owner].get("staffCount") != 1):
                    raise ValueError("Invalid pending Roman ownership")
                # Older readers accept one row per attack. Prefer the above-staff mark.
                if paired_placements or owner != prior[0]:
                    projected.append((owner, number, side))
                prior = key
            _pack(output, "i", len(projected))
            for row in projected:
                _pack(output, "iBB", *row)
    if policy.printed_expression_wire is not None:
        expression_wire = policy.printed_expression_wire
        output.write(expression_wire.encode(
            score, available=guide_version >= expression_wire.WIRE_VERSION,
            artificial_touches=guide_version >= expression_wire.ARTIFICIAL_TOUCH_WIRE_VERSION,
            supplemental_fingerings=guide_version >= expression_wire.SUPPLEMENTAL_FINGERING_WIRE_VERSION))
    if write_tail is not None:
        write_tail(output, score, guide_version, normalized_measures, normalized_notes, accepted)
    if output.tell() > MAX_GUIDE_BYTES:
        raise ValueError("Guide exceeds cache limit")
    return output.getvalue()


def write_new(path, score, guide_version=GUIDE_VERSION):
    """Create one candidate guide without replacing any existing result."""
    write_new_with(path, score, guide_version, encode)


def write_new_with(path, score, guide_version, encoder):
    """Apply the same create-only file contract to every guide distribution."""
    path = Path(path)
    if path.exists():
        raise FileExistsError(path)
    data = encoder(score, guide_version)
    path.parent.mkdir(parents=True, exist_ok=True)
    descriptor, temporary = tempfile.mkstemp(prefix=".guide-", dir=path.parent)
    try:
        with os.fdopen(descriptor, "wb") as stream:
            stream.write(data)
            stream.flush()
            os.fsync(stream.fileno())
        os.link(temporary, path)
    finally:
        if os.path.exists(temporary):
            os.unlink(temporary)
