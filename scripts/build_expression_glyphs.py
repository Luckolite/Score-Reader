#!/usr/bin/env python3
"""Reproduce recognition rasters from a supplied SIL-OFL Bravura font, never score pixels."""
# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
from PIL import ImageFont

from _bravura_glyphs import arguments, write_glyphs


def main():
    args = arguments(__doc__)
    font = ImageFont.truetype(str(args.font), 256)
    glyphs = []
    for start in (0xECA2, 0xE1D2):
        # Whole has no stem orientation; keep one kind for its duplicate template.
        for offset in range(11):
            kind = 1 if offset == 0 else offset + 2
            glyphs.append((kind, start + offset))
    for code in (0xE4CE, 0xE4CF):
        glyphs.append((13 + code - 0xE4CE, code))
    write_glyphs(args, font, glyphs, 0x45584731, [
        'https://smufl.formats.music/latest/tables/metronome-marks.html',
        'https://smufl.formats.music/latest/tables/holds-and-pauses.html',
    ], {
        'whole': 0xECA2, 'half': 0xECA3, 'half-down': 0xECA4,
        'quarter': 0xECA5, 'quarter-down': 0xECA6, 'eighth': 0xECA7,
        'sixteenth': 0xECA9, 'breath-comma': 0xE4CE,
        'breath-tick': 0xE4CF, 'upbow': 0xE612,
    })


if __name__ == '__main__':
    main()
