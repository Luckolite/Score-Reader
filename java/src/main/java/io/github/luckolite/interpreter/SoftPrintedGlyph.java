// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Recheck fragmented semantic masks against the original and corrected engraving. */
final class SoftPrintedGlyph {
    private SoftPrintedGlyph() {}

    // The staff rule through a natural may erase its hairlines. Require both crossbars,
    // an open counter and opposite surviving tips, not just two dark horizontal marks.
    static boolean natural(byte[] ink, int width, int height, float cx, float y, float gap) {
        if (ink == null || ink.length != (long) width * height || !(gap >= 9 && gap <= 36)
                || !(cx > gap && cx + gap < width && y >= 1.6f * gap && y + 1.6f * gap < height))
            return false;
        int center = sample(ink, width, cx, y);
        if (center < 175) return false;
        for (int side = -1; side <= 1; side += 2) {
            float dy = side * gap;
            int bar = sample(ink, width, cx - .06f * dy, y + .43f * dy);
            if (bar > 155 || bar + 55 > center) return false;
            int staggered = 0, reversed = 0;
            for (int i = 0; i <= 8; i++) {
                float row = y + dy * (.72f + i * .09f);
                int tip = sample(ink, width, cx + .17f * dy, row);
                int blank = sample(ink, width, cx - .17f * dy, row);
                // A crossing rule can obscure both tips at the same height.
                if (tip + 18 <= blank && blank >= 180) staggered++;
                if (blank + 28 <= tip && tip >= 180) reversed++;
            }
            if (staggered < 2 || reversed > 1) return false;
        }
        return true;
    }

    /** A missing spine can leave just one crossbar labelled as a head. Look for
     * a narrow pair of ink bands with an open counter and offset end strokes. */
    static boolean brokenNatural(byte[] gray, byte[] raw, int w, int h, float x, float y, float gap) {
        if (raw == null || gray == null || raw == gray || raw.length != gray.length
                || raw.length != (long) w * h || !(gap >= 10 && gap <= 36)
                || !(x > gap && x + gap < w && y > 2 * gap && y + 2 * gap < h)) return false;
        for (int ix = -1; ix <= 1; ix++) {
            float column = x + ix * .08f * gap;
            for (int step = -3; step <= 3; step++) {
                float center = y + gap * step * .09f;
                if (opposedTips(raw, w, column, center, gap)
                        && opposedTips(gray, w, column, center, gap)) return true;
            }
        }
        return false;
    }

    private static boolean opposedTips(byte[] image, int w, float x, float y, float gap) {
        int total = 0;
        if (sample(image, w, x, y) < 125) return false;
        for (int side = -1; side <= 1; side += 2) {
            float d = side * gap;
            int band = 0, thick = 0;
            for (int j = -2; j <= 2; j++) {
                float col = x + j * .1f * gap;
                float row = y + .46f * d - j * .04f * gap;
                if (sample(image, w, col, row) < 125) band++;
                if (sample(image, w, col, row - gap * .10f) < 140
                        && sample(image, w, col, row + gap * .10f) < 140) thick++;
            }
            if (band < 3 || thick < 2) return false;
            int stroke = 0, reverse = 0;
            for (int j = 8; j <= 15; j++) {
                float row = y + d * j * .1f;
                int tip = 255, blank = 255;
                for (int i = 2; i <= 4; i++) {
                    tip = Math.min(tip, sample(image, w, x + d * i * .1f, row));
                    blank = Math.min(blank, sample(image, w, x - d * i * .1f, row));
                }
                if (tip + 18 <= blank && blank >= 165) stroke++;
                if (blank + 36 <= tip && tip >= 165) reverse++;
            }
            if (reverse > 2) return false;
            total += stroke - reverse;
        }
        return total >= 2;
    }

    /** A single steep beam can have a head-shaped semantic mask at its end.
     * Require a continuous dark core with exposed paper along both edges. */
    static boolean diagonalBeam(byte[] gray, byte[] raw, byte[] labels, int w, int h,
            float x, float y, float gap) {
        if (raw == null || gray == null || raw == gray || labels == null
                || raw.length != gray.length || raw.length != labels.length
                || raw.length != (long) w * h || !(gap >= 10 && gap <= 36)
                || !(x > 4 * gap && x + 4 * gap < w && y > 4 * gap && y + 4 * gap < h)
                || sample(raw, w, x, y) > 120) return false;
        for (int side = -1; side <= 1; side += 2) {
            for (int slope = -7; slope <= 7; slope++) {
                if (Math.abs(slope) < 3) continue;
                float dx = side * 2.25f * gap;
                float rowAtTip = y + slope * dx * .1f;
                if (sample(labels, w, x + dx, rowAtTip) != OmrMeasurePostProcessor.SYMBOL
                        && sample(labels, w, x + dx, rowAtTip + gap * .35f) != OmrMeasurePostProcessor.SYMBOL
                        && sample(labels, w, x + dx, rowAtTip - gap * .35f) != OmrMeasurePostProcessor.SYMBOL) continue;
                for (int offset = -4; offset <= 4; offset++) {
                    float base = y + offset * gap * .1f;
                    int clear = 0, beam = 0;
                    for (int i = -1; i <= 10; i++) {
                        float col = x + side * i * .25f * gap;
                        float row = base + slope * .025f * side * i * gap;
                        if (!beamCore(raw, w, col, row, gap) || !beamCore(gray, w, col, row, gap)) break;
                        if (sample(labels, w, col, row) == OmrMeasurePostProcessor.SYMBOL) beam++;
                        if (sample(raw, w, col, row - gap * .70f) > 150
                                && sample(raw, w, col, row + gap * .70f) > 150) clear++;
                        if (i == 10 && clear >= 5 && beam >= 4) return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean beamCore(byte[] image, int w, float x, float y, float gap) {
        return sample(image, w, x, y) < 95 && sample(image, w, x, y - gap * .10f) < 130
                && sample(image, w, x, y + gap * .10f) < 130;
    }

    private static int sample(byte[] ink, int width, float x, float y) {
        return ink[Math.round(y) * width + Math.round(x)] & 255;
    }

    /** Track a pair of sloping rails through the mask. Unlike a slur each is thick
     * and separated from its neighbour by a continuous narrow paper channel. */
    static boolean rails(byte[] gray, byte[] raw, int width, int height, float x, float y, float gap) {
        if (gray == null || raw == null || gray.length != (long) width * height || raw.length != gray.length
                || !(gap >= 9 && gap <= 36) || !(x > 3 * gap && x + 3 * gap < width
                && y > 4 * gap && y + 4 * gap < height) || sample(raw, width, x, y) > 140) return false;
        for (int side = -1; side <= 1; side += 2) {
            float step = side * gap;
            if (sample(raw, width, x, y + step) > 145) continue;
            for (int phase = -2; phase <= 2; phase++) {
                float base = y + phase * .1f * gap;
                if (!cross(raw, width, x, base, step)) continue;
                for (int dir = -1; dir <= 1; dir += 2) {
                    for (int i = -7; i <= 7; i++) {
                        if (Math.abs(i) < 3) continue;
                        int count = 0;
                        for (int col = -1; col <= 10; col++) {
                            float dx = dir * col * .25f * gap;
                            float yy = base + i * .1f * dx;
                            if (cross(raw, width, x + dx, yy, step)
                                    && cross(gray, width, x + dx, yy, step)) count++;
                            else if (col <= 1 || count < col - 1) break;
                        }
                        if (count >= 10) return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean cross(byte[] ink, int width, float x, float y, float step) {
        int a = Math.max(sample(ink, width, x, y - .14f * step), sample(ink, width, x, y + .14f * step));
        int b = Math.max(sample(ink, width, x, y + .86f * step), sample(ink, width, x, y + 1.14f * step));
        int paper = sample(ink, width, x, y + .5f * step);
        return a < 155 && b < 155 && paper > Math.max(a, b) + 28;
    }

    // The two little semantic heads are the crossbars. The detached shaft tips
    // must still have accidental labels in the two diagonally opposed corners.
    static boolean tips(byte[] labels, int width, float x, float y, float gap) {
        for (int side = -1; side <= 1; side += 2) {
            int count = 0;
            for (int i = 8; i <= 14; i++)
                if (sample(labels, width, x + side * .17f * gap, y + side * i * .1f * gap)
                        == OmrMeasurePostProcessor.CLEF_OR_KEY) count++;
            if (count < 2) return false;
        }
        return true;
    }

    // A washed-out pedal release can break into disconnected petals at the
    // default threshold. Verify the same eight rays at the source contrast.
    static boolean rosette(byte[] raw, int width, int height, int x, int y, float gap) {
        int radius = Math.round(2 * gap);
        int left = x - radius, top = y - radius, right = x + radius, bottom = y + radius;
        if (left < 0 || top < 0 || right > width || bottom > height) return false;
        return !new PrintedInkComponents().scan(raw, width, left, top, right, bottom, 180,
                (l, t, r, b, count) -> {
                    int w = r - l, h = b - t;
                    if (x < l || x >= r || y < t || y >= b || l <= left || r >= right || t <= top
                            || b >= bottom || h < gap * 1.4f || h > gap * 2.2f
                            || Math.abs(w - h) > .19f * h) return true;
                    byte[] tile = new byte[w * h];
                    for (int j = 0; j < h; j++)
                        for (int i = 0; i < w; i++)
                            tile[j * w + i] = (byte) Math.max(0, (raw[(t + j) * width + l + i] & 255) - 29);
                    return !PrintedPedalGlyphs.isPedalRosette(tile, w, 0, 0, w, h);
                });
    }

    // At a staff rule the sharp's vertical strokes may lose their intersection.
    // Require both steep crossbars, their counter, and the exposed outer tips.
    static boolean sharp(byte[] ink, int width, int height, float x, float y, float gap) {
        if (ink == null || ink.length != (long) width * height || !(gap >= 12 && gap <= 36)
                || !(x > gap && x + gap < width && y > 1.5f * gap && y + 1.5f * gap < height))
            return false;
        int center = sample(ink, width, x, y);
        for (int side = -1; side <= 1; side += 2) {
            float dy = side * gap;
            int dark = 0, stagger = 0;
            for (int j = -3; j <= 3; j++) {
                float dx = j * .09f * gap;
                int bar = sample(ink, width, x + dx, y + dy * .38f - .55f * dx);
                if (bar < 150 && bar + 24 < center) dark++;
            }
            for (int j = 8; j <= 12; j++) {
                float row = y + dy * j * .1f;
                int tip = sample(ink, width, x - .23f * dy, row);
                int paper = sample(ink, width, x + .23f * dy, row);
                if (paper >= 165 && tip + 13 < paper) stagger++;
            }
            if (dark < 6 || stagger < 2) return false;
        }
        return true;
    }
}
