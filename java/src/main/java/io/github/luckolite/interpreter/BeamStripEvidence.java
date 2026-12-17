// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A beam mistaken for a head has parallel edges even through the proposed head. */
final class BeamStripEvidence {
    private BeamStripEvidence() {}

    static boolean strip(byte[] gray, byte[] raw, int width, int height, float cx, float cy, float gap) {
        if (gap < 8 || raw == null || gray == null || raw == gray || raw.length != gray.length
                || gray.length != (long) width * height) return false;
        int x = Math.round(cx), y = Math.round(cy);
        if (x < 1.6f * gap || y < 1.8f * gap || x + 1.6f * gap >= width || y + 1.8f * gap >= height
                || (gray[y * width + x] & 255) > 150) return false;
        for (int step = 0; step <= 6; step++) {
            float slope = ((step + 1) / 2) * (step % 2 == 0 ? -.10f : .10f);
            if (straight(gray, width, x, y, gap, slope) && straight(raw, width, x, y, gap, slope)) return true;
        }
        // A terminal mask may cover the last stem. Follow the strip inward
        // only when a shaft extends beyond the strip on the same side in both images.
        if (x < 3 * gap || x + 3 * gap >= width || y < 2.6f * gap || y + 2.6f * gap >= height) return false;
        for (int side = -1; side <= 1; side += 2) {
            if (!shaft(gray, raw, width, x, y, side, gap)) continue;
            int dx = Math.round(-side * gap);
            for (int step = -3; step <= 3; step++) {
                float slope = step * .1f;
                int centerY = y + Math.round(dx * slope);
                if (straight(gray, width, x + dx, centerY, gap, slope)
                        && straight(raw, width, x + dx, centerY, gap, slope)) return true;
            }
        }
        return false;
    }

    private static boolean shaft(byte[] gray, byte[] raw, int width, int x, int y, int side, float gap) {
        int span = Math.round(gap * 2f);
        for (int i = Math.round(.2f * gap); i <= .65f * gap; i++) {
            for (int direction = -1; direction <= 1; direction += 2) {
                int start = y * width + x + side * i;
                if ((gray[start - direction * width * Math.round(gap * .8f)] & 255) < 150) continue;
                int j = 0;
                while (j < span && (gray[start] & 255) < 150 && (raw[start] & 255) < 150) {
                    start += direction * width;
                    j++;
                }
                if (j == span) return true;
            }
        }
        return false;
    }

    private static boolean straight(byte[] image, int width, int x, int y, float gap, float slope) {
        int min = Math.round(.38f * gap), max = Math.round(1.15f * gap);
        int left = 0, right = 0, minA = max, minB = max, maxA = 0, maxB = 0;
        int thin = max, thick = 0;
        int missed = 0, low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        // Ignore up to four interrupted columns at stems and crossing marks.
        // Require support beyond a normal head width on both sides.
        for (int i = -6; i <= 6; i++) {
            int dx = Math.round(i * gap * .25f);
            int index = (y + Math.round(dx * slope)) * width + x + dx;
            int a = 0, b = 0;
            while (a <= max && (image[index - a * width] & 255) < 150) a++;
            while (b <= max && (image[index + b * width] & 255) < 150) b++;
            if (a == 0 || a + b - 1 < min || a + b - 1 > max) {
                if (++missed > 4) return false;
                continue;
            }
            if (i <= -4) left++;
            if (i >= 4) right++;
            minA = Math.min(minA, a);
            minB = Math.min(minB, b);
            maxA = Math.max(maxA, a);
            maxB = Math.max(maxB, b);
            if (maxA - minA > .3f * gap || maxB - minB > .3f * gap) return false;
            thin = Math.min(thin, a + b - 1);
            thick = Math.max(thick, a + b - 1);
            if (thick - thin > .32f * gap) return false;
            low = Math.min(low, a - b);
            high = Math.max(high, a - b);
            if (high - low > .42f * gap) return false;
        }
        return left >= 1 && right >= 1 && left + right >= 4;
    }
}
