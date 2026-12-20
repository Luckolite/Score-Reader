#!/usr/bin/env python3
"""Reproduce recognition rasters from a supplied SIL-OFL Bravura font, never score pixels."""
# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
from PIL import ImageFont

from _bravura_glyphs import arguments, write_glyphs


def main():
    args = arguments(__doc__)
    font = ImageFont.truetype(str(args.font), 256)
    write_glyphs(args, font, [(1, 0xE650), (2, 0xE655), (3, 0xE651), (4, 0xE659), (5, 0xE65A)], 0x50444731, [
        'https://smufl.formats.music/latest/tables/keyboard-techniques.html',
    ], {'pedal-down': 0xE650, 'pedal-up': 0xE655})


if __name__ == '__main__':
    main()
