# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Read and compare written notes for the synthetic and real-score benchmarks."""
from collections import Counter
from fractions import Fraction
import xml.etree.ElementTree as xml


STEPS = dict(C=0, D=2, E=4, F=5, G=7, A=9, B=11)
METRICS = {
    "pitch": ("part", "staff", "measure", "onset", "pitch"),
    "rhythm": ("part", "staff", "measure", "onset", "duration"),
    "staffIndependent": ("part", "measure", "onset", "pitch", "duration"),
    "exact": ("part", "staff", "measure", "onset", "pitch", "duration"),
}


def written_notes(path):
    root = xml.parse(path).getroot()
    if root.tag != "score-partwise":
        raise ValueError(f"Expected uncompressed, partwise MusicXML: {path}")
    yield from score_notes(root)


def score_notes(root):
    for part_number, part in enumerate(root.findall("part"), 1):
        divisions = 1
        for measure_number, measure in enumerate(part.findall("measure"), 1):
            cursor = last_onset = Fraction(0)
            for element in measure:
                if element.tag == "attributes":
                    divisions = int(element.findtext("divisions", str(divisions)))
                    continue
                ticks = element.findtext("duration")
                if ticks is None:
                    continue
                duration = Fraction(int(ticks), divisions)
                if element.tag == "backup":
                    cursor -= duration
                elif element.tag == "forward":
                    cursor += duration
                elif element.tag == "note":
                    if element.find("chord") is None:
                        last_onset = cursor
                        cursor += duration
                    pitch = element.find("pitch")
                    if pitch is None:
                        continue
                    yield {
                        "part": part_number,
                        "staff": int(element.findtext("staff", "1")),
                        "measure": measure_number,
                        "onset": last_onset,
                        "pitch": (int(pitch.findtext("octave")) + 1) * 12
                                 + STEPS[pitch.findtext("step")]
                                 + Fraction(pitch.findtext("alter", "0")),
                        "duration": duration,
                    }


def compare(reference, prediction):
    result = {"referenceNotes": len(reference), "predictedNotes": len(prediction)}
    for metric, fields in METRICS.items():
        expected = Counter(tuple(note[key] for key in fields) for note in reference)
        observed = Counter(tuple(note[key] for key in fields) for note in prediction)
        result[metric] = {"matched": sum((expected & observed).values())}
    exact = result["exact"]["matched"]
    result["exact"].update(missed=len(reference) - exact, extra=len(prediction) - exact)
    result["staffIndependent"]["staffOnly"] = result["staffIndependent"]["matched"] - exact
    return result


def summarize(rows):
    reference = sum(row["referenceNotes"] for row in rows)
    prediction = sum(row["predictedNotes"] for row in rows)
    aggregate = {"referenceNotes": reference, "predictedNotes": prediction}
    for metric in METRICS:
        # Stored runs predate the staff diagnostic. Omit it for the entire
        # group if any row is missing it, keeping the denominator consistent.
        if metric == "staffIndependent" and any(metric not in row for row in rows):
            continue
        matches = sum(row[metric]["matched"] for row in rows)
        aggregate[metric] = {
            "matched": matches,
            "precision": matches / prediction if prediction else 0.0,
            "recall": matches / reference if reference else 0.0,
            "f1": 2 * matches / (reference + prediction) if reference + prediction else 0.0,
        }
    matches = aggregate["exact"]["matched"]
    aggregate["exact"].update(missed=reference - matches, extra=prediction - matches)
    if "staffIndependent" in aggregate:
        diagnostic = aggregate["staffIndependent"]
        diagnostic["staffOnly"] = diagnostic["matched"] - matches
    return aggregate
