# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""No external renderer, score or font required."""
import unittest

from PIL import Image, ImageDraw, ImageOps

from visual_evidence import compare, distance, profile


def glyphs(steps, gap=16, spacing=4, thin=False, joined=False):
    width = gap * (spacing * len(steps) + 4)
    image = Image.new('L', (width, gap * 14), 236 if thin else 255)
    draw = ImageDraw.Draw(image)
    tone = 120 if thin else 30
    top = 5 * gap
    for line in range(5):
        y = top + line * gap
        draw.line((gap, y, width - gap, y), tone, 1)
    for i, step in enumerate(steps):
        x = gap * (3 + spacing * i)
        y = top + round(step * gap / 2)
        radius = round(gap * (.5 if thin else .65))
        draw.ellipse((x - radius, y - gap * .4, x + radius, y + gap * .4), tone)
        draw.line((x + radius, y, x + radius, y - gap * 3), tone, 1 if thin else 2)
    if joined:
        draw.line((gap * 3 + radius, y - gap * 3, x + radius, y - gap * 3),
                  tone, round(gap * .35))
    return image


class EvidenceTest(unittest.TestCase):
    def test_different_stroke_scale_spacing_and_contrast(self):
        steps = [4, 6, 8, 7, 5]
        source = profile(glyphs(steps))
        variants = [steps, [4, 6, 6, 7, 5], [4, 6, 7, 5]]
        rendered = [profile(glyphs(v, gap=12, spacing=6, thin=True)) for v in variants]
        self.assertEqual(compare(source, rendered)['preferred_index'], 0)
        self.assertEqual(compare(source, rendered[::-1])['preferred_index'], 2)

    def test_horizontal_connection_keeps_independent_stems(self):
        image = glyphs([6, 6, 6, 6], joined=True)
        self.assertEqual(len(profile(image)), 4)

    def test_padding_and_resizing_preserve_body_preference(self):
        source = glyphs([6, 6, 6, 6], gap=20, joined=True)
        truth = profile(glyphs([6, 6, 6, 6], spacing=6, thin=True))
        shifted = profile(glyphs([6, 6, 8, 6], spacing=6, thin=True))
        for scale in (.85, 1., 1.15):
            view = source.resize(tuple(round(n * scale) for n in source.size),
                                 Image.Resampling.LANCZOS)
            for padding in ((1, 0, 0, 0), (17, 13, 7, 31)):
                padded = ImageOps.expand(view, border=padding, fill=255)
                self.assertEqual(compare(profile(padded), [shifted, truth])['preferred_index'], 1)

    def test_erased_rule_abstains(self):
        image = glyphs([6, 6, 6, 6], joined=True)
        ImageDraw.Draw(image).line((0, 7 * 16, image.width, 7 * 16), 255)
        with self.assertRaises(ValueError):
            profile(image)

    def test_tilt_abstains(self):
        with self.assertRaises(ValueError):
            profile(glyphs([3, 4, 6, 7, 9]).rotate(3, fillcolor=255))

    def test_duplicate_and_near_tie_abstain(self):
        first = profile(glyphs([4, 8, 6, 7]))
        second = profile(glyphs([4, 8, 6, 6]))
        self.assertIsNone(compare(first, [first, first])['preferred_index'])
        self.assertIsNone(compare(first, [first, second], margin=1)['preferred_index'])
        self.assertAlmostEqual(distance(first, second), distance(second, first))
        self.assertGreater(distance(first, second), 0)

    def test_empty_or_multiple_staff_abstain(self):
        staff = glyphs([5, 3, 7])
        pair = Image.new('L', (staff.width, staff.height * 2), 255)
        with self.assertRaises(ValueError):
            profile(pair)
        pair.paste(staff)
        pair.paste(staff, (0, staff.height))
        with self.assertRaises(ValueError):
            profile(pair)


if __name__ == '__main__':
    unittest.main()
