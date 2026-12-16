# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Rescore frozen MusicXML exports and compare engines on all and shared cases."""
import argparse
from collections import Counter, defaultdict
import json
import math
from pathlib import Path
from statistics import mean

from compare_runs import IDENTITY, index_cases
from run import check_corpus, compare, hash_file, load_notes, load_score, summarize, write_json


def measure_count(path):
    return max((len(part.findall("measure")) for part in load_score(path).findall("part")), default=0)


def events(notes):
    bars = defaultdict(Counter)
    for n in notes:
        bars[n["measure"]][n["staff"], n["onset"], n["pitch"], n["duration"]] += 1
    return bars


def diagnostics(truth, prediction, expected, observed):
    reference, output = events(truth), events(prediction)
    perfect = sum(reference[i] == output[i] for i in range(1, min(expected, observed) + 1))

    def overlap(*keys):
        def counts(notes):
            return Counter(tuple(note[k] for k in keys) for note in notes)
        return sum((counts(truth) & counts(prediction)).values())

    return dict(perfectMeasures=perfect, measures=max(expected, observed),
                ignoringStaff=overlap("measure", "onset", "pitch", "duration"),
                ignoringTiming=overlap("measure", "staff", "pitch"))


def totals(rows):
    if not rows:
        return None
    notes = summarize(rows)
    denominator = notes["referenceNotes"] + notes["predictedNotes"]
    return dict(inputs=len(rows), exports=sum(r["status"] == "ok" for r in rows),
                notationScored=sum(r["notationStatus"] == "ok" for r in rows),
                exact=notes["exact"], exactF1=notes["exact"]["f1"],
                ignoringStaffF1=2 * sum(r["ignoringStaff"] for r in rows) / denominator,
                ignoringTimingF1=2 * sum(r["ignoringTiming"] for r in rows) / denominator,
                perfectMeasures=sum(r["perfectMeasures"] for r in rows),
                measures=sum(r["measures"] for r in rows),
                meanOmrNed=mean(r["omrNed"] for r in rows))


def compare_engines(manifest, engines):
    cases = {}
    identity = versions = None
    results = {}
    digest = hash_file(manifest)
    for label, receipt, predictions, notation in engines:
        if label in results:
            raise ValueError(f"Duplicate engine label {label}")
        receipt, predictions, notation = map(Path, (receipt, predictions, notation))
        report = json.loads(receipt.read_bytes())
        marks = json.loads(notation.read_bytes())
        current = {k: report["run"][k] for k in IDENTITY}
        if current["manifestSha256"] != digest or (identity is not None and identity != current):
            raise ValueError(f"Different inputs or scorer for {label}")
        if marks["manifestSha256"] != digest or marks["noteResultsSha256"] != hash_file(receipt):
            raise ValueError(f"Unrelated notation receipt for {label}")
        if versions is not None and versions != marks["versions"]:
            raise ValueError("Different notation scorer versions")
        identity, versions = current, marks["versions"]
        notes, scores = index_cases(report), index_cases(marks)
        if not cases:
            for case, _, truth in check_corpus(manifest, set(notes)):
                key = case["id"]
                if key in cases or Path(key).name != key:
                    raise ValueError(f"Invalid case ID {key}")
                cases[key] = truth, measure_count(manifest.parent / case["reference"]["file"])
        if notes.keys() != cases.keys() or scores.keys() != cases.keys():
            raise ValueError(f"Different case IDs for {label}")
        rows = {}
        for key, (truth, expected) in cases.items():
            row, mark = notes[key], scores[key]
            status = row["status"]
            prediction, observed = [], 0
            if status == "ok":
                path = predictions / f"{key}.musicxml"
                if not path.is_file():
                    path = predictions / f"{key}.mxl"
                if hash_file(path) != row["predictionSha256"]:
                    raise ValueError(f"Changed export for {label} {key}")
                prediction, observed = load_notes(path), measure_count(path)
            metrics = compare(truth, prediction)
            if any(row[k] != v for k, v in metrics.items()):
                raise ValueError(f"Note results differ for {label} {key}")
            ned = mark["omrNed"]
            if not math.isfinite(ned) or ned < 0 or (mark["status"] != "ok" and ned != 1):
                raise ValueError(f"Invalid notation error for {label} {key}")
            rows[key] = dict(status=status, notationStatus=mark["status"], omrNed=ned,
                             **metrics, **diagnostics(truth, prediction, expected, observed))
        results[label] = dict(cases=rows, allInputs=totals(list(rows.values())),
                              noteResultsSha256=hash_file(receipt), notationSha256=hash_file(notation))
    common = [k for k in cases if all(e["cases"][k]["status"] == "ok" for e in results.values())]
    for engine in results.values():
        engine["commonExports"] = totals([engine["cases"][k] for k in common])
    return dict(identity=identity, notationVersions=versions, commonIds=common, engines=results)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--engine", action="append", nargs=4, required=True,
                        metavar=("LABEL", "RESULTS", "EXPORTS", "NOTATION"))
    args = parser.parse_args()
    if len(args.engine) < 2:
        parser.error("Specify at least two engines")
    result = compare_engines(args.manifest, args.engine)
    write_json(args.output, result)
    for name, engine in result["engines"].items():
        for group in ("allInputs", "commonExports"):
            s = engine[group]
            if s:
                print(f"{name} {group}  {s['exports']}/{s['inputs']} exports  "
                      f"{s['exactF1']:.2%} F1  {s['perfectMeasures']}/{s['measures']} perfect measures  "
                      f"{s['meanOmrNed']:.2%} mean OMR-NED")


if __name__ == "__main__":
    main()
