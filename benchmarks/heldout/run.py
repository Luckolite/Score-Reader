# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Run the CPU benchmark or rescore an existing directory of raw MusicXML."""
import argparse
import json
from pathlib import Path
import platform
import sys
from time import perf_counter
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from scoring import compare, score_notes as score_notes, summarize, written_notes


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path, help="Directory for raw outputs and metrics")
    parser.add_argument("--rescore", action="store_true", help="Score existing raw MusicXML without running OMR")
    parser.add_argument("--threads", type=int, default=2)
    args = parser.parse_args()
    metadata = {}
    if not args.rescore:
        from score_reader import Interpreter, __version__, write_musicxml

        args.output.mkdir(parents=True, exist_ok=False)
        engine = Interpreter(threads=args.threads)
        with ZipFile(engine.jar) as jar:
            decoder_sha = jar.read(
                "io/github/luckolite/interpreter/native-decoder-sha256.txt",
            ).decode("ascii").strip()
        metadata = {
            "packageVersion": __version__,
            "modelSha256": engine.model_sha256,
            "decoderSourceSha256": decoder_sha,
            "system": platform.platform(),
            "processor": platform.processor(),
            "threads": args.threads,
        }
    rows = {}
    for source in sorted(HERE.glob("*.png")):
        name = source.stem
        result_file = args.output / f"{name}.musicxml"
        seconds = None
        if not args.rescore:
            started = perf_counter()
            document = engine.interpret_document(source)
            seconds = perf_counter() - started
            (args.output / f"{name}.json").write_text(
                json.dumps(document, indent=2, allow_nan=False) + "\n", encoding="utf-8",
            )
            write_musicxml(document, result_file)
        row = compare(list(written_notes(source.with_suffix(".musicxml"))),
                      list(written_notes(result_file)))
        if seconds is not None:
            row["recognitionSeconds"] = round(seconds, 3)
        rows[name] = row
    if not rows:
        raise ValueError("No benchmark source pages found")
    summary = summarize(list(rows.values()))
    if not args.rescore:
        summary["secondsPerPage"] = round(
            sum(row["recognitionSeconds"] for row in rows.values()) / len(rows), 3,
        )
    result = json.dumps({"run": metadata, "pages": rows, "microAverage": summary}, indent=2) + "\n"
    if not args.rescore:
        (args.output / "results.json").write_text(result, encoding="utf-8")
    print(result, end="")


if __name__ == "__main__":
    main()
