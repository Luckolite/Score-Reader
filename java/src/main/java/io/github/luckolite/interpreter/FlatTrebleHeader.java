// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Compact early G clefs with a closed curl on the second line and a flat signature. */
final class FlatTrebleHeader {
    record Header(float rule, float bottom, float gap, int flats, boolean fraction) {
        boolean owns(float x, float y) {
            float u = (x - rule) / gap, v = (bottom - y) / gap;
            return u > .8f && u < 3.1f && v > 1.25f && v < 3.1f
                    || fraction && u > 8 && u < 9.35f && v > 2.4f && v < 4;
        }
    }

    static Header read(byte[] ink, int w, int h, float bottom, float g) {
        if (!(g >= 12 && g <= 36 && bottom >= 5 * g && bottom + .5f * g < h)
                || ink == null || ink.length != (long) w * h || w < 20 * g) return null;
        for (int x = Math.round(.7f * g); x <= 8 * g; x++) {
            int count = 0;
            for (int y = Math.round(bottom - 3.45f * g); y <= bottom; y++)
                if ((ink[y * w + x] & 255) < 150) count++;
            if (count < 3.12f * g) continue;
            var approx = new Raster(ink, w, bottom, g, x);
            int top = approx.rail(4);
            if (top < 0) continue;
            int base = new Raster(ink, w, top + 4 * g, g, x).rail(0);
            if (base < 0) continue;
            float spacing = (base - top) * .25f;
            if (Math.abs(spacing - g) > .09f * g || base + .65f * spacing >= h || base < 5 * spacing) continue;
            var r = new Raster(ink, w, base, spacing, x);
            if (r.band(1.1f, 2.8f, -.6f, -.25f, .12f)
                    || r.band(1.15f, 2.65f, 4.22f, 4.82f, .2f)
                    || !r.horizontal(0, 4.5f, 2.9f, 3.1f, 3.32f)
                    || !r.horizontal(0, 4.5f, 1.9f, 2.1f, 3.32f)
                    || !r.horizontal(0, 4.5f, .9f, 1.1f, 3.32f)) continue;
            if (!r.band(.9f, 1.55f, .75f, 1.75f, .7f)
                    || !r.band(2.2f, 3.1f, .6f, 1.22f, .43f)
                    || !r.band(1.25f, 2.8f, 2.28f, 2.9f, .35f)
                    || !r.band(1.42f, 2.5f, -.06f, .53f, .12f)) continue;
            // E-flat may be above B-flat, rather than in the next column.
            float b = r.flat(4.7f, 5.75f, 2);
            if (b < 0) continue;
            float e = r.flat(b - .23f, b + 1.52f, 3.5f);
            if (e < 0) continue;
            float a = r.flat(e + .73f, e + 1.55f, 1.5f);
            if (e < b + .5f && a < 0) continue;
            if (a > 0 && r.flat(a + .6f, a + 1.6f, 3) > 0) continue;
            boolean fraction = a > 0 && e < b + .5f
                    && r.band(8.65f, 9.4f, 2.55f, 3.85f, .85f)
                    && r.band(8.65f, 9.4f, .18f, 1.8f, 1.28f)
                    && r.horizontal(7.85f, 9.45f, .56f, .84f, 1.37f)
                    && r.horizontal(8.12f, 9.3f, 2.53f, 2.72f, .87f);
            return new Header(x, base, spacing, a > 0 ? 3 : 2, fraction);
        }
        return null;
    }

    private record Raster(byte[] ink, int width, float bottom, float gap, int rule) {
        int x(float dx) { return Math.round(rule + dx * gap); }
        int y(float dy) { return Math.round(bottom - dy * gap); }
        int rail(int line) {
            int best = -1, score = Math.round(3.4f * gap);
            float margin = line == 0 ? .4f : .68f;
            for (int row = y(line + margin); row <= Math.min(ink.length / width - 1, y(line - margin)); row++) {
                int black = 0;
                for (int col = rule; col < x(5); col++)
                    if ((ink[row * width + col] & 255) < 150) black++;
                if (black > score) {
                    best = row;
                    score = black;
                }
            }
            return best;
        }
        boolean band(float left, float right, float low, float high, float span) {
            int rows = 0;
            for (int row = y(high); row <= y(low); row++)
                for (int col = x(left); col <= x(right); col++)
                    if ((ink[row * width + col] & 255) < 150) {
                        rows++;
                        break;
                    }
            return rows >= gap * span;
        }
        boolean horizontal(float left, float right, float low, float high, float span) {
            for (int row = y(high); row <= y(low); row++) {
                int black = 0;
                for (int col = x(left); col <= x(right); col++)
                    if ((ink[row * width + col] & 255) < 150) black++;
                if (black >= gap * span) return true;
            }
            return false;
        }
        float flat(float left, float right, float center) {
            for (int col = x(left); col <= x(right); col++) {
                float d = (col - rule) / gap;
                if (band(d, d + .12f, center - .23f, center + .78f, .84f)
                        && band(d + .33f, d + .65f, center - .22f, center + .2f, .25f)
                        && horizontal(d, d + .62f, center - .36f, center - .11f, .3f)
                        && !band(d + .35f, d + .7f, center + .36f, center + .77f, .31f))
                    return d;
            }
            return -1;
        }
    }
}
