#!/usr/bin/env python3
# Copyright 2027 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Render Score-Reader's native PDF grammar for Java hosts without Python."""
import argparse
import json
from pathlib import Path
import runpy

ROOT = Path(__file__).resolve().parents[1]
TARGET = ROOT / "java/src/main/java/io/github/luckolite/interpreter/PdfTextSource.java"
BEGIN = "    // BEGIN generated patterns (scripts/generate_pdf_grammar.py)\n"
END = "    // END generated patterns\n"


def render():
    spec = runpy.run_path(str(ROOT / "src/sheet_music_recognition/_pdf_grammar.py"))
    encoded = [f'    public static final String RHYTHM = "{spec["RHYTHM"]}";']
    for gap in ("WORD_GAP", "SPACE_GAP"):
        encoded.append(f"    public static final float {gap} = {spec[gap]}f;")
    for name, value in spec['PATTERNS'].items():
        regex = value.replace('@WORD@', r'[\p{L}\p{N}\p{M}]').replace('@LETTER@', r'[\p{L}\p{M}]')
        literal = json.dumps(regex.replace('(?i:', '(?iu:'), ensure_ascii=False)
        encoded.append(f'    static final Pattern {name} =\n            Pattern.compile({literal});')
    old = TARGET.read_text(encoding='utf-8')
    prefix, rest = old.split(BEGIN)
    _, suffix = rest.split(END)
    return prefix + BEGIN + '\n'.join(encoded) + '\n' + END + suffix


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    output = render()
    if args.check:
        if output != TARGET.read_text(encoding="utf-8"):
            raise SystemExit("Stale PDF grammar. Run scripts/generate_pdf_grammar.py")
    else:
        TARGET.write_text(output, encoding="utf-8", newline="\n")
