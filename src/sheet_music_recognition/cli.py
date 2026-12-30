# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Local image/PDF to JSON, MIDI, MP3, MusicXML or engraved PDF."""
import argparse
import json
from pathlib import Path
import sys
import logging
import subprocess
from contextlib import contextmanager

from .sheet_layouts import LAYOUTS
from .document import interpret_document
from .reader import Interpreter, PAGE_LAYOUTS, _DEFAULT_METER, _GENERAL_RECOGNITION_WARNINGS
from .midi import write_midi
from .musicxml import write_musicxml


@contextmanager
def _ocr_diagnostics():
    # Redirected progress may land on a slow sink. Keep model warnings and
    # errors, and leave interactive diagnostics at the library's level.
    if sys.stderr.isatty():
        yield
        return
    logger = logging.getLogger("RapidOCR")

    def warnings_only(record):
        return record.levelno >= logging.WARNING

    logger.addFilter(warnings_only)
    try:
        yield
    finally:
        logger.removeFilter(warnings_only)


def _same_file(left, right):
    # Resolve nonexistent output paths too. Distinct existing hard links
    # need a filesystem identity check in addition to path equality.
    return left.resolve() == right.resolve() or (
        left.exists() and right.exists() and left.samefile(right)
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path, nargs="?", help="Image or PDF to recognize, or MusicXML to engrave")
    parser.add_argument("--demo", action="store_true", help="Recognize the bundled sample score")
    parser.add_argument("--output", "-o", type=Path)
    parser.add_argument("--midi", type=Path)
    parser.add_argument("--mp3", type=Path, help="Optional synthesized audio preview")
    parser.add_argument("--ffmpeg", type=Path, help="FFmpeg executable for MP3 export")
    parser.add_argument("--mp3-bitrate", type=int, default=192, choices=(64, 96, 128, 160, 192, 256, 320))
    parser.add_argument("--written-pitch", action="store_true", help="Keep printed pitches and declare verified instrument intervals in --musicxml")
    parser.add_argument("--musicxml", type=Path, help="Optional concert-pitch MusicXML export")
    parser.add_argument("--sheet-pdf", type=Path, help="Optional engraved PDF using Score-Engraver")
    parser.add_argument("--layout", choices=LAYOUTS, help="Sheet PDF layout (default: original)")
    parser.add_argument("--page-layout", choices=PAGE_LAYOUTS, default="auto",
                        help="Split a spread, select a side or turn the source upright")
    parser.add_argument("--no-retry", action="store_true", help="Skip the second-scale meter check")
    parser.add_argument("--meter", help="Explicit initial meter (default fallback: 4/4)")
    parser.add_argument("--bpm", type=float, default=120, help="Initial quarter-note BPM for exports")
    parser.add_argument("--key-fifths", type=int,
                        help="Fallback key: sharps positive, flats negative, zero for no sharps or flats")
    parser.add_argument("--instrument", choices=("violin",),
                        help="Use standard violin tuning to resolve printed open-string harmonics")
    parser.add_argument("--width", type=int, help="Use a fixed analysis width in pixels")
    parser.add_argument("--threads", type=int, default=2, help="Recognition worker threads (1..32, default: 2)")
    parser.add_argument("--model", type=Path, help="Custom TFLite model with the documented tensor contract")
    parser.add_argument("--pages", help="One-based comma-separated PDF pages, in reading order")
    parser.add_argument("--annotations", type=Path, help="JSON list of annotation objects, one per selected page")
    args = parser.parse_args()
    if args.written_pitch and not args.musicxml:
        parser.error("--written-pitch requires --musicxml")
    layout = args.layout
    if layout and not args.sheet_pdf:
        parser.error("--layout requires --sheet-pdf")
    if args.output is None and not args.sheet_pdf:
        parser.error("--output is required unless exporting a sheet PDF")
    if args.demo == (args.input is not None):
        parser.error("Provide an input file or use --demo")
    if args.demo:
        args.input = Path(__file__).parent / "data" / "scale.png"
    try:
        meter = _DEFAULT_METER if args.meter is None else tuple(int(n) for n in args.meter.split("/"))
        if len(meter) != 2:
            raise ValueError("Use --meter numerator/denominator")
        if not 15 <= args.bpm <= 400:
            raise ValueError("BPM must be 15..400")
        if args.pages is not None and not args.pages.strip():
            raise ValueError("Provide page numbers with --pages or omit it to read the whole PDF")
        annotations = json.loads(args.annotations.read_text(encoding="utf-8")) if args.annotations else None
        if annotations is not None and not isinstance(annotations, list):
            raise ValueError("Annotations must be a JSON list, one object per selected page")
        outputs = [p for p in (args.output, args.midi, args.mp3, args.musicxml, args.sheet_pdf) if p]
        inputs = ((args.input, "input score"), (args.annotations, "annotations"), (args.model, "model"))
        for index, output in enumerate(outputs):
            if any(_same_file(output, other) for other in outputs[:index]):
                raise ValueError("Outputs must use different files")
            for source, label in inputs:
                if source is not None and _same_file(output, source):
                    raise ValueError("Output must not overwrite the " + label)
        if args.ffmpeg and not args.mp3:
            raise ValueError("--ffmpeg requires --mp3")
        if args.mp3:
            from .audio import find_ffmpeg
            encoder = Path(find_ffmpeg(args.ffmpeg))
            if any(_same_file(output, encoder) for output in outputs):
                raise ValueError("Output must not overwrite the FFmpeg executable")
        if args.sheet_pdf:
            from .sheet_pdf import require_runtime, write_sheet_pdf
            if args.input.suffix.lower() in (".xml", ".musicxml", ".mxl"):
                if any((args.output, args.midi, args.mp3, args.musicxml, args.pages, args.annotations, args.model)):
                    raise ValueError("MusicXML input supports sheet PDF output only")
                write_sheet_pdf(None, args.sheet_pdf, musicxml=args.input, layout=layout or "original")
                return
            runtime = require_runtime()
        pages = [int(number) for number in args.pages.split(",")] if args.pages is not None else None
        # Initialize the bundled model alongside OCR preparation on the first page.
        use_deferred_model = args.model is None and annotations is None
        options = {}
        if args.page_layout != "auto":
            options["page_layout"] = args.page_layout
        if args.no_retry:
            options["retry_uncertain"] = False
        engine = Interpreter(args.model, args.threads, _defer_model=use_deferred_model, **options)

        def progress(_completed, _total, source_page):
            print(f"Read page {source_page}", file=sys.stderr)

        with _ocr_diagnostics():
            document = interpret_document(
                engine, args.input, pages=pages, meter=meter, bpm=args.bpm,
                key_fifths=args.key_fifths, width=args.width,
                annotations=annotations, progress=progress, instrument=args.instrument,
                _release_after_prediction=use_deferred_model,
            )
        results = document["pages"]
        for index, page in enumerate(results, 1):
            number = page.get("sourcePage", index)
            for warning in dict.fromkeys(page.get("warnings", ())):
                if warning not in _GENERAL_RECOGNITION_WARNINGS:
                    print(f"Page {number}: {warning}", file=sys.stderr)
        if args.output:
            args.output.parent.mkdir(parents=True, exist_ok=True)
            args.output.write_text(json.dumps(document, indent=2, allow_nan=False) + "\n", encoding="utf-8")
        if args.midi:
            args.midi.parent.mkdir(parents=True, exist_ok=True)
            write_midi(document, args.midi, args.bpm)
        if args.musicxml:
            args.musicxml.parent.mkdir(parents=True, exist_ok=True)
            write_musicxml(document, args.musicxml, written_pitch=args.written_pitch)
        if args.sheet_pdf:
            write_sheet_pdf(document, args.sheet_pdf, musicxml=args.musicxml, layout=layout or "original", _runtime=runtime)
        if args.mp3:
            from .audio import write_mp3
            write_mp3(document, args.mp3, args.bpm, ffmpeg=args.ffmpeg, bitrate=args.mp3_bitrate)
        print(f"Wrote {len(results)} page(s), {sum(len(p['events']) for p in results)} detected notes to {args.output or args.sheet_pdf}", file=sys.stderr)
    except subprocess.TimeoutExpired as error:
        parser.exit(1, f"Decoder timed out after {error.timeout:g} seconds\n")
    except (ValueError, RuntimeError, OSError, KeyError, TypeError) as error:
        parser.exit(1, str(error) + "\n")


if __name__ == "__main__":
    main()
