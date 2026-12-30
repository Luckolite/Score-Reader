# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Admit only additive, optically located members of established attacks."""


def _omit(row, *keys):
    return {k: v for k, v in row.items() if k not in keys}


def _mapped(obj, indices):
    if isinstance(obj, list):
        return [_mapped(v, indices) for v in obj]
    if not isinstance(obj, dict):
        return obj
    out = {k: _mapped(v, indices) for k, v in obj.items()}
    if "noteIndex" in obj:
        out["noteIndex"] = indices[obj["noteIndex"]]
    if obj.get("id", "").startswith(("beam-completion:", "rising-transfer:")):
        prefix, i = obj["id"].rsplit(":", 1)
        out["id"] = f"{prefix}:{indices[int(i)]}"
    return out


def _clock(old, new, indices, peers, notes):
    # Re-segmentation changes the mask checksum and its aggregate glyph census.
    keys = "origin", "noteCount", "printedValues", "voiceGroups", "glyphLedgers"
    if _omit(old, *keys) != _omit(new, *keys):
        return False
    if _omit(old["origin"], "labelsSha256") != _omit(new["origin"], "labelsSha256"):
        return False
    if old["noteCount"] != len(indices) or new["noteCount"] != len(indices) + len(peers):
        return False
    mutable = "population", "coveredUnique", "noteMembers", "unknownMembers", "coverageSha256"
    if [_omit(v, *mutable) for v in old["glyphLedgers"]] != [_omit(v, *mutable) for v in new["glyphLedgers"]]:
        return False
    adjacent = set().union(*peers.values())
    for v in new["printedValues"]:
        if v["noteIndex"] in peers:
            n = notes[v["noteIndex"]]
            if (v["kind"] != "UNKNOWN" or v["status"] != "OBSERVATION"
                    or (v["measure"], v["staff"], v["staffs"]) != _lane(n)):
                return False

    def observations(rows):
        for row in rows:
            if row["noteIndex"] in adjacent and row["kind"] == "UNKNOWN" and row["status"] == "OBSERVATION":
                row = _omit(row, "route", "originalExit", "baseBeats", "beams", "admissionFlags")
            yield row

    retained = (v for v in new["printedValues"] if v["noteIndex"] not in peers)
    if list(observations(_mapped(old["printedValues"], indices))) != list(observations(retained)):
        return False

    def group(g, mapping):
        return dict(_omit(g, "membersSha256"), ordinal=mapping[g["ordinal"]],
                    noteIndices=[mapping[i] for i in g["noteIndices"]])

    kept = []
    for g in new["voiceGroups"]:
        added = peers.keys() & g["noteIndices"]
        if not added:
            kept.append(_omit(g, "membersSha256"))
        elif (g["sourceRoute"] != "paired-raster-continuous-shaft" or g["status"] != "SOURCE_PREMISE"
              or (g["measure"], g["staff"], g["staffs"]) != _lane(notes[next(iter(added))])
              or len(added) != 1 or g["kind"] != "ATTACK_CHORD" or g["restIndices"]
              or len(g["noteIndices"]) != 2 or not peers[next(iter(added))].intersection(g["noteIndices"])):
            return False
    return kept == [group(g, indices) for g in old["voiceGroups"]]


def _lane(n):
    return n["measureIndex"], n["staffIndex"], n["staffCount"]


def accepts(original, candidate, sites):
    """Compare decoder pages before export. Site measure and staff are zero-based."""
    try:
        return _check(original, candidate, set(map(tuple, sites)))
    except (AttributeError, KeyError, IndexError, TypeError, ValueError, OverflowError):
        return False


def _check(original, candidate, sites):
    if _omit(original, "score", "events", "printedAccidentals") != _omit(candidate, "score", "events", "printedAccidentals"):
        return False
    old, new = original["score"], candidate["score"]
    sources = "beamSource", "slurSource", "tremoloSource"
    if _omit(old, "notes", "clockContextSource", *sources) != _omit(new, "notes", "clockContextSource", *sources):
        return False
    before, after = old["notes"], new["notes"]
    if not 0 < len(after) - len(before) <= len(sites):
        return False
    indices, additions = {}, set()
    for j, note in enumerate(after):
        i = len(indices)
        if i < len(before) and before[i] == note:
            indices[i] = j
        else:
            additions.add(j)
    if len(indices) != len(before):
        return False
    if _mapped(original.get("printedAccidentals"), indices) != candidate.get("printedAccidentals"):
        return False
    for key in sources:
        if key not in old and key not in new:
            continue
        prior, current = old[key], new[key]
        origins = current["noteOrigins"]
        if len(origins) != len(after) or len(prior["noteOrigins"]) != len(before):
            return False
        mapping, used = {}, set()
        for origin in origins:
            if origin is not None:
                if origin["pageIndex"] != 0 or origin["noteIndex"] in used:
                    return False
                used.add(origin["noteIndex"])
        for i, j in indices.items():
            old_origin = prior["noteOrigins"][i]
            if old_origin is not None:
                mapping[old_origin["noteIndex"]] = origins[j]["noteIndex"]
        if len(set(mapping.values())) != len(mapping):
            return False
        if _mapped(prior, mapping) != dict(current, noteOrigins=[origins[j] for j in indices.values()]):
            return False

    events, retained = {}, []
    for e in candidate["events"]:
        j = e.get("sourceNoteIndex")
        if j in additions:
            if j in events:
                return False
            events[j] = e
        else:
            retained.append(e)
    expected = [dict(e, sourceNoteIndex=indices[e["sourceNoteIndex"]]) if "sourceNoteIndex" in e else e
                for e in original["events"]]
    if retained != expected or events.keys() != additions:
        return False
    peers = {}
    for j, e in events.items():
        n = after[j]
        m, staff, step = n["measureIndex"], n["staffIndex"], n["staffStep"]
        if (_lane(n) != _lane(e) or not 0 <= m < len(new["measures"]) or n["visualSize"] != "FULL" or n["writtenAccidental"] != 2
                or n["tupletDivisor"] != 1 or n["crossStaffBeam"] or n["tiedFromPrevious"]
                or e["tiedFromPrevious"] or n["stemDirection"] not in (-1, 0, 1)
                or e["durationFallback"] or e["durationBeats"] <= 0):
            return False
        bar = new["measures"][m]
        x = (bar["left"] + (bar["right"] - bar["left"]) * n["positionInMeasure"]) * original["width"]
        y = n["pageY"] * original["height"]
        if not (abs(e["x"] - x) <= .1 and abs(e["y"] - y) <= .1):
            return False
        matches = {s for s in sites if s[:2] == (m, staff) and s[4] == step and 10 <= s[5] <= 22
                   and max(abs(x - s[2]), abs(y - s[3])) <= .30 * s[5]}
        if not matches:
            return False
        sites -= matches
        gap = min(s[5] for s in matches)
        pitches, anchors = set(), set()
        for a in retained:
            if (a["measureIndex"], a["staffIndex"]) != (m, staff) or "sourceNoteIndex" not in a:
                continue
            i = a["sourceNoteIndex"]
            p = after[i]
            if _lane(p) != _lane(n):
                return False
            if p["staffStep"] == step:
                if abs(a["x"] - x) < .85 * gap or p["writtenAccidental"] != 2:
                    return False
                pitches.add(a["midi"])
            elif (abs(a["x"] - x) <= .35 * gap and 2 <= abs(p["staffStep"] - step) <= 8
                  and abs(a["y"] - y + (p["staffStep"] - step) * gap / 2) <= max(.35, .08 * abs(p["staffStep"] - step)) * gap):
                if _omit(a, "sourceNoteIndex", "x", "y", "midi") != _omit(e, "sourceNoteIndex", "x", "y", "midi"):
                    return False
                if _omit(n, "positionInMeasure", "pageY", "staffStep", "stemDirection") == _omit(
                        p, "positionInMeasure", "pageY", "staffStep", "stemDirection"):
                    anchors.add(i)
        if pitches != {e["midi"]} or not any(abs(after[i]["staffStep"] - step) <= 4 for i in anchors):
            return False
        peers[j] = anchors
    return ("clockContextSource" not in old and "clockContextSource" not in new
            or _clock(old["clockContextSource"], new["clockContextSource"], indices, peers, after))
