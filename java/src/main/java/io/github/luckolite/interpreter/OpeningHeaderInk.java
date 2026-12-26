// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Assign a small head-like fragment to a complete opening clef and repeated meter. */
final class OpeningHeaderInk {
    private OpeningHeaderInk() {}

    static boolean owns(byte[] ink, int width, int height, float top, float gap, float left,
            int minX, int maxX, int minY, int maxY, int area) {
        if (ink == null || ink.length != (long) width * height || !Float.isFinite(gap)
                || !Float.isFinite(top) || !Float.isFinite(left) || gap < 9 || gap > 48
                || area < 1 || area > .5f * gap * gap || maxX - minX > gap * 1.1f
                || maxY - minY > gap * 1.4f || minY < top || maxY > top + gap * 4.1f
                || minX < left - gap * 4 || maxX > left + gap * 2.3f) return false;
        int start = Math.round(left - 4.6f * gap), end = Math.round(left + 2.7f * gap);
        int y0 = Math.round(top - 1.65f * gap), y1 = Math.round(top + 5.85f * gap);
        if (start < 0 || end >= width || y0 < 0 || y1 >= height) return false;
        // Remove only the horizontal rule bands from the projection. A separate
        // attack or projecting stem interrupts the two complete glyphs.
        int run = -1, clefLeft = -1, clefRight = -1;
        int low = height, high = -1, count = 0;
        for (int x = start; x <= end; x++) {
            int hits = 0, first = height, last = -1;
            for (int y = y0; y <= y1; y++) {
                if ((ink[y * width + x] & 255) >= 150) continue;
                float phase = (y - top) / gap;
                if (phase > -.15f && phase < 4.15f && Math.abs(phase - Math.round(phase)) < .15f) continue;
                first = Math.min(first, y);
                last = y;
                hits++;
            }
            if (hits > 1) {
                if (run < 0) run = x;
                count += hits;
                low = Math.min(low, first);
                high = Math.max(high, last);
                continue;
            }
            if (run < 0) continue;
            float span = (x - run) / gap;
            if (clefLeft >= 0) {
                if (run - clefRight < gap * .4f || run - clefRight > gap * 1.8f
                        || Math.abs(run - left) > gap * .65f || span < 1.15f || span > 2.1f
                        || low < top - gap * .08f || high > top + gap * 4.08f
                        || low > top + gap * .46f || high < top + gap * 3.54f
                        || count < 1.05f * gap * gap) return false;
                boolean compact = area <= .38f * gap * gap && maxX - minX <= gap * .82f
                        && maxY - minY <= gap * .9f;
                if (!(minX >= clefLeft - 1 && maxX <= clefRight && maxX < left - gap * .4f
                        || compact && minX >= run - 1 && maxX <= x)) return false;
                return repeated(ink, width, run, x, top, gap);
            }
            if (span >= 2.1f && span <= 3.5f && low < top - gap * .68f
                    && high > top + gap * 4.62f && count > 3 * gap * gap) {
                clefLeft = run;
                clefRight = x;
            }
            run = -1;
            low = height;
            high = -1;
            count = 0;
        }
        return false;
    }

    private static boolean repeated(byte[] ink, int width, int left, int right, float top, float gap) {
        int offset = Math.round(gap * 2);
        for (int shift = offset - 1; shift <= offset + 1; shift++) {
            int overlap = 0, union = 0, spread = 0;
            for (int y = Math.round(top); y < top + gap * 2; y++) {
                float phase = (y - top) / gap, other = (y + shift - top) / gap;
                if (Math.abs(phase - Math.round(phase)) < .16f
                        || Math.abs(other - Math.round(other)) < .16f) continue;
                int row = 0;
                for (int x = left; x < right; x++) {
                    boolean a = (ink[y * width + x] & 255) < 150;
                    boolean b = (ink[(y + shift) * width + x] & 255) < 150;
                    if (a || b) union++;
                    if (a && b) { overlap++; row++; }
                }
                if (row > gap * .95f) spread++;
            }
            if (spread >= gap * .08f && overlap > gap * gap * .52f && overlap >= union * .82f)
                return true;
        }
        return false;
    }
}
