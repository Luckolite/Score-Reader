# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Ephemeral source evidence for an ordered full-document PDF decode."""
from copy import copy
from pathlib import Path
import re
from zipfile import BadZipFile, ZipFile


def decoder_reports_adjacent_meter(jar):
    """Check once per ordered read so older cached decoders keep their ordinary path."""
    if jar is None:
        return False
    try:
        with ZipFile(jar) as archive:
            archive.getinfo("io/github/luckolite/interpreter/AdjacentMeterObservation.class")
    except (OSError, BadZipFile, KeyError):
        return False
    return True


class AdjacentMeterContext:
    def __init__(self, document_sha, page_count, selected):
        self.document_sha = document_sha
        self.page_count = page_count
        self.selected = frozenset(selected)
        self._latest = None

    def observe_page(self, page):
        return page in self.selected and (page - 1 in self.selected or page + 1 in self.selected)

    def take_proof(self, page, evidence, meter, folder, score):
        previous = self._latest
        number = score.get("firstMeasureNumber", 0)
        last_number = number + len(score["measures"]) if number > 0 else 0
        self._latest = (page, evidence["meter"], last_number) if evidence.get("meter") else None
        if (page not in self.selected or page - 1 not in self.selected
                or previous is None or previous[:2] != (page - 1, list(meter))
                or number == 1 or number > 0 and previous[2] > 0 and number != previous[2]
                or not evidence.get("unmarked")):
            return ()
        proof = Path(folder) / "verified-meter.txt"
        remote = (evidence["original"], evidence["labels"], evidence["corrected"])
        fields = ("meter-evidence-1", page - 1, page, self.page_count, evidence["width"],
                  evidence["height"], *meter, self.document_sha, *remote)
        proof.write_text(" ".join(map(str, fields)), encoding="ascii")
        return ("--verified-meter", str(proof), "--source-document", self.document_sha)


def _raster(score):
    origin = (score.get("clockContextSource") or {}).get("origin") or {}
    return (origin.get("width"), origin.get("height"), origin.get("annotationRasterSha256"),
            origin.get("labelsSha256"), origin.get("rasterSha256"))


class _CheckedAttempt(AdjacentMeterContext):
    """Hold a single candidate's observation until its host selects that exact raster."""

    def __init__(self, document_sha, page_count, selected, isolated_decoder, verify):
        super().__init__(document_sha, page_count, selected)
        self.isolated_decoder = isolated_decoder
        self.verify = verify
        self.page = selected[0]
        self.original_notes = None
        self.observation = None

    def take_proof(self, page, evidence, meter, folder, score):
        if page != self.page or score.get("openingPickup") or not score.get("measures"):
            return ()
        printed = score.get("meterChanges", ())
        if self._latest is None:
            if (len(printed) != 1 or evidence.get("unmarked")
                    or not 0 <= printed[0]["measureIndex"] < len(score["measures"])
                    or evidence.get("meter") != [printed[0]["numerator"], printed[0]["denominator"]]):
                return ()
        elif printed or evidence.get("meter") or evidence.get("unmarked") is not True:
            return ()
        origin = (score.get("clockContextSource") or {}).get("origin") or {}
        identity = _raster(score)
        if (not all(identity)
                or origin.get("documentSha256", "") not in ("", self.document_sha)
                or origin.get("physicalPageIndex", -1) not in (-1, page)
                or origin.get("physicalPageCount", 0) not in (0, self.page_count)
                or identity != tuple(evidence.get(k) for k in (
                    "width", "height", "original", "labels", "corrected"))
                or not self.verify(page, score)):
            return ()
        self.observation = identity
        proof = super().take_proof(page, evidence, meter, folder, score)
        if proof:
            self.original_notes = score["notes"]
        return proof


class _PageAttempts:
    def __init__(self, context):
        self.context = context
        self.candidates = []

    def begin_attempt(self):
        # Every alternative observes only the previously selected page.
        return copy(self.context)

    def record(self, page, attempt):
        self.candidates.append((_raster(page["score"]), page["score"]["notes"], attempt))

    def select(self, score, choice):
        identity = _raster(score)
        matches = [(notes, attempt) for frame, notes, attempt in self.candidates if frame == identity]
        self.candidates.clear()
        if choice != "retained" or len(matches) != 1:
            return None
        notes, attempt = matches[0]
        if attempt.observation != identity or notes != score["notes"]:
            return None
        return attempt


def read_adjacent_pair(document_sha, page_count, previous, current, read_page, *, verify, isolated_decoder):
    """Re-read an explicit pair without changing either cached page.

    read_page(index, attempts) returns the selected score and review choice.
    verify(index, score) matches each ordinary read against the host's held
    snapshot before its evidence can authorize a retry. No page is inferred
    from a cache key, and alternate reads never inherit one another's evidence.
    """
    if (not isinstance(document_sha, str) or not re.fullmatch("[0-9a-f]{64}", document_sha)
            or not all(type(n) is int for n in (previous, current, page_count))
            or not 0 <= previous == current - 1 or not current < page_count <= 10000):
        raise ValueError("Meter context requires an authenticated adjacent page pair")
    context = _CheckedAttempt(document_sha, page_count, (previous, current), isolated_decoder, verify)
    first = _PageAttempts(context)
    score, choice = read_page(previous, first)
    selected = first.select(score, choice)
    if selected is None or selected._latest is None or not verify(previous, score):
        return None

    # Only a selected and still verified predecessor may seed the next read.
    context._latest = selected._latest
    context.page = current
    second = _PageAttempts(context)
    score, choice = read_page(current, second)
    selected = second.select(score, choice)
    if selected is None or not _rhythm_edit(selected.original_notes, score["notes"]):
        return None
    return score


def _rhythm_edit(before, after):
    if before is None or len(before) != len(after) or before == after:
        return False
    for old, new in zip(before, after):
        if old == new:
            continue
        if any(old.get(key) != new.get(key) for key in old.keys() | new.keys()
               if key not in ("beamCount", "augmentationDots", "unbeamedDurationBeats")):
            return False
    return True


def retain_rhythm_only(original, candidate):
    before, after = original["score"], candidate["score"]
    if any(original.get(key) != candidate.get(key) for key in original.keys() | candidate.keys()
           if key not in ("events", "score", "timingReviewMeasures", "headReviewMeasures")):
        return original
    if (any(before.get(key) != after.get(key) for key in before.keys() | after.keys() if key != "notes")
            or not _rhythm_edit(before["notes"], after["notes"])):
        return original
    events = original["events"]
    reread = candidate["events"]
    if len(events) != len(reread) or any(
        any(old.get(key) != new.get(key) for key in old.keys() | new.keys()
            if key not in ("startBeat", "durationBeats", "durationFallback"))
        for old, new in zip(events, reread)
    ):
        return original
    if not set(candidate.get("timingReviewMeasures", ())).issubset(original.get("timingReviewMeasures", ())):
        return original
    # The first read can include independent alternate-scale pitch evidence.
    # A same-raster timing retry cannot dismiss that evidence or add a new dispute.
    if not set(candidate.get("headReviewMeasures", ())).issubset(original.get("headReviewMeasures", ())):
        return original
    replacement = dict(original, score=after, events=candidate["events"])
    if "timingReviewMeasures" in candidate:
        replacement["timingReviewMeasures"] = candidate["timingReviewMeasures"]
    else:
        replacement.pop("timingReviewMeasures", None)
    return replacement
