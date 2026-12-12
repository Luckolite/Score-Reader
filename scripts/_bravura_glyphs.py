# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Render and package recognition glyphs from an installed music font."""
import argparse
import hashlib
import json
from pathlib import Path
import struct
from PIL import Image, ImageDraw, ImageFont, ImageChops

def raster(font, code, height=64):
    l,t,r,b=font.getbbox(chr(code))
    canvas=Image.new('L',(r-l+8,b-t+8),255)
    ImageDraw.Draw(canvas).text((4-l,4-t),chr(code),font=font,fill=0)
    box=ImageChops.invert(canvas).getbbox()
    if box is None:
        raise ValueError(f'Empty glyph U+{code:04X}')
    image=canvas.crop(box)
    return image.resize((round(image.width*height/image.height),height),Image.Resampling.LANCZOS)

def arguments(description):
    parser = argparse.ArgumentParser(description=description)
    parser.add_argument('--font', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--fixture-dir', type=Path,
                        help='Also render the original synthetic test sprites at 96 pixels high')
    return parser.parse_args()


def write_glyphs(args, font, glyphs, magic, smufl, fixtures):
    images = [(kind, code, raster(font, code)) for kind, code in glyphs]
    data = bytearray(struct.pack('>II', magic, len(images)))
    for kind, _, image in images:
        data.extend(struct.pack('>III', kind, image.width, image.height))
        data.extend(image.tobytes())
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_bytes(data)
    args.output.with_suffix('.json').write_text(json.dumps(dict(
        license='SIL-OFL-1.1', source='https://github.com/steinbergmedia/bravura',
        smufl=smufl,
        font_sha256=hashlib.sha256(args.font.read_bytes()).hexdigest(),
        raster_sha256=hashlib.sha256(data).hexdigest(),
        rendering=dict(fontSize=256, height=64, resize='Pillow LANCZOS', grayscale=True),
        glyphs=[dict(kind=kind, codepoint=f'U+{code:04X}', width=image.width, height=image.height)
                for kind, code, image in images]), indent=2)+'\n', encoding='utf-8')
    if args.fixture_dir:
        args.fixture_dir.mkdir(parents=True, exist_ok=True)
        for name, code in fixtures.items():
            raster(font, code, 96).save(args.fixture_dir / (name + '.png'))
