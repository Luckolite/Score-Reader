// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A hairpin widens past one head. A tie must return toward that head. */
final class HairpinTieGuard {
    private HairpinTieGuard() {}

    static boolean onlyHairpin(byte[] prepared, byte[] original, int width, int height,
            float left, float right, float center, float gap) {
        if (prepared == null || original == null || width < 1 || height < 1
                || prepared.length != (long) width * height || original.length != prepared.length
                || !(gap >= 10 && gap <= 36 && right - left >= 6 * gap && right - left <= 14 * gap)
                || !(left > 1.5f * gap && right < width - 1.5f * gap
                        && center > 2.5f * gap && center < height - 2.5f * gap)) return false;
        int margin = Math.round(1.25f * gap);
        int a = Math.round(left) + margin, b = Math.round(right) - margin;
        int y = Math.round(center), reach = Math.round(2f * gap);
        int l = span(prepared, width, a, y - reach, y + reach);
        int r = span(prepared, width, b, y - reach, y + reach);
        if (l < 0 || r < 0 || Math.abs(l - r) < .27f * gap) return false;
        int start = l < r ? a : b, end = l < r ? b : a;
        int apex = apexOffset(prepared, width, start, end, y, reach, gap);
        return apex != 0 && (prepared == original
                || Math.abs(apexOffset(original, width, start, end, y, reach, gap) - apex) <= .12f * gap);
    }

    private static int span(byte[] ink, int w, int x, int top, int bottom) {
        int first = -1, last = -1;
        for (int y = top; y <= bottom; y++) {
            if ((ink[y * w + x] & 255) >= 155) continue;
            if (first < 0) first = y;
            last = y;
        }
        return first < 0 ? -1 : last - first;
    }

    private static int apexOffset(byte[] ink, int w, int start, int end, int y, int reach, float gap) {
        int step = Integer.compare(end, start), past = end + step * Math.round(2.5f * gap);
        int apex = -1, upper = -1, lower = -1;
        for (int x = start; ; x += step) {
            // Outside the inter-head corridor, inspect only the two expected arms.
            int top = y - reach, bottom = y + reach;
            if ((x - end) * step > 0) {
                if (apex < y) bottom = y - Math.round(.63f * gap);
                else top = y + Math.round(.63f * gap);
            }
            int first = -1, last = -1, strokes = 0, pixels = 0;
            for (int row = top; row <= bottom; row++) {
                if ((ink[row * w + x] & 255) >= 155) continue;
                if (first < 0) first = row;
                if (last != row - 1) strokes++;
                last = row;
                pixels++;
            }
            if (first < 0 || strokes > 2 || pixels > .64f * gap) return 0;
            if (x == start) {
                apex = (first + last) / 2;
                upper = first;
                lower = last;
                if (strokes != 1 || pixels > .34f * gap || Math.abs(apex - y) < .95f * gap)
                    return 0;
            }
            if (Math.abs(first + last - 2 * apex) > .36f * gap
                    || first > upper + .08f * gap || last < lower - .08f * gap) return 0;
            upper = Math.min(upper, first);
            lower = Math.max(lower, last);
            if ((x - end) * step >= 0 && (strokes != 2 || last - first < .56f * gap)) return 0;
            if (x == past) return last - first > .8f * gap ? apex - y : 0;
        }
    }
}
