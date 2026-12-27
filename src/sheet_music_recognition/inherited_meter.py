# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Ephemeral source evidence for an ordered full-document PDF decode."""
from pathlib import Path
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


def retain_rhythm_only(original, candidate):
    before, after = original["score"], candidate["score"]
    if any(original.get(key) != candidate.get(key) for key in original.keys() | candidate.keys()
           if key not in ("events", "score", "timingReviewMeasures", "headReviewMeasures")):
        return original
    if before == after or any(before.get(key) != after.get(key) for key in before.keys() | after.keys()
                              if key != "notes"):
        return original
    if len(before["notes"]) != len(after["notes"]):
        return original
    for old, new in zip(before["notes"], after["notes"]):
        if any(old.get(key) != new.get(key) for key in old.keys() | new.keys()
               if key not in ("beamCount", "augmentationDots", "unbeamedDurationBeats")):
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
