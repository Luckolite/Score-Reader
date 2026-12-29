// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Optical checks for matching, tall G clefs in a choir system. */
final class ChoralTreble {
    record Mark(int x, float gap, boolean dots) {
        boolean aligned(Mark other) {
            return other != null && Math.abs(other.x - x) <= 1.15f * gap
                    && Math.abs(other.gap - gap) < .14f * gap;
        }
    }

    static Mark read(byte[] gray, int w, int h, int x, int y, int right, int end, float top, float g) {
        return read(gray, w, h, x, y, right, end, top, g, 2);
    }

    static Mark readTallOpening(byte[] gray, int w, int h, int x, int y, int right, int end, float top, float g) {
        return read(gray, w, h, x, y, right, end, top, g, 2.65f);
    }

    private static Mark read(byte[] gray, int w, int h, int x, int y, int right, int end, float top, float g,
            float maxAscent) {
        if (gray == null || gray.length != (long) w * h || !(g >= 10 && g <= 36 && top > 2 * g
                && top + 6 * g < h && x > 0 && x < .22f * w && x + 5.2f * g < w
                && right - x >= 1.85f * g && right - x <= 3.35f * g && end - y >= 4.55f * g
                && y <= top + 1.25f * g && y >= top - maxAscent * g
                && end >= top + 5 * g && end <= top + 6.4f * g)) return null;
        if (y < top - 2 * g) {
            int first = y + Math.round(.25f * g), last = Math.round(top - 1.4f * g);
            int supported = 0;
            for (int row = first; row <= last; row++)
                if (ink(gray, row * w, x + .5f * g, right, 2)) supported++;
            if (supported < (last - first + 1) * .7f) return null;
        }
        // A small header slope can shift the staff by half a space at the left edge.
        int best = 0, origin = Math.round(top);
        for (int start = Math.round(top - .6f * g); start <= top + .6f * g; start++) {
            int score = 0;
            for (int line = 0; line < 5; line++) {
                int row = Math.round(start + line * g) * w;
                for (int col = x; col <= x + 4.8f * g; col++)
                    if ((gray[row + col] & 255) <= 165) score++;
            }
            if (score > best) {
                best = score;
                origin = start;
            }
        }
        if (best < 11 * g || origin < 1.5f * g || origin + 6 * g >= h) return null;
        top = origin;
        // The top of a thin loop often falls outside the model's mask.
        int ascender = 0, left = 0, curl = 0;
        for (int row = Math.round(top - 1.4f * g); row <= top + 5.8f * g; row++) {
            float height = (row - top) / g;
            if (height < -.16f && ink(gray, row * w, x + .65f * g, right, 2)) ascender++;
            if (height > 1.6f && height < 3.55f && ink(gray, row * w, x, x + .56f * g, 2)) left++;
            if (height > 4.3f && ink(gray, row * w, x + .22f * g, right - .32f * g, 2)) curl++;
        }
        if (ascender < .32f * g || left < 1.2f * g || curl < .79f * g) return null;
        for (int col = Math.round(right + .32f * g); col <= right + .93f * g; col++)
            if (dot(gray, w, col, Math.round(top + 2.5f * g), g)
                    && dot(gray, w, col, Math.round(top + 3.5f * g), g))
                return new Mark(x, g, true);
        return new Mark(x, g, false);
    }

    private static boolean ink(byte[] gray, int row, float from, float to, int needed) {
        for (int x = Math.round(from); x <= to; x++)
            if ((gray[row + x] & 255) <= 150 && --needed == 0) return true;
        return false;
    }

    private static boolean dot(byte[] gray, int w, int x, int y, float g) {
        int outer = Math.round(.33f * g), core = Math.round(.17f * g);
        int filled = 0, margin = 0;
        for (int dy = -outer; dy <= outer; dy++)
            for (int dx = -outer; dx <= outer; dx++) {
                if ((gray[(y + dy) * w + x + dx] & 255) > 160) continue;
                if (Math.max(Math.abs(dy), Math.abs(dx)) == outer) margin++;
                if (Math.abs(dx) <= core && Math.abs(dy) <= core) filled++;
            }
        return filled >= (2 * core + 1) * (2 * core + 1) * .55f && margin < .22f * g;
    }
    // Recover a second sharp only when both pairs of crossbars and the
    // intervening open counter are present before the time signature.
    static int pair(byte[] labels, byte[] gray, int w, int h, int start, float top, float g) {
        if (labels == null || gray == null || labels.length != (long) w * h || gray.length != labels.length
                || !(g >= 12 && g <= 36 && start >= g * 7 && start <= w && top > 2 * g && top + 4 * g < h))
            return -1;
        for (int step = -1; step <= 5; step++) {
            float y = top + .25f * step * g;
            for (int x = Math.round(start - 3.7f * g); x <= start - 1.6f * g; x++) {
                if (!sharp(labels, gray, w, x, Math.round(y + 1.5f * g), g)) continue;
                for (int prev = Math.round(x - 1.54f * g); prev <= x - .98f * g; prev++)
                    if (sharp(labels, gray, w, prev, Math.round(y), g)) return x;
            }
        }
        return -1;
    }

    private static boolean sharp(byte[] labels, byte[] gray, int w, int cx, int cy, float g) {
        int step = Math.round(.24f * g), width = Math.round(.42f * g);
        int middle = 0, model = 0;
        for (int dy = -step; dy <= step; dy++) {
            int pos = (cy + dy) * w + cx;
            if ((gray[pos] & 255) > 160 && (gray[pos - step] & 255) < 165
                    && (gray[pos + step] & 255) < 165) middle++;
            if (labels[pos - step] == OmrMeasurePostProcessor.CLEF_OR_KEY
                    || labels[pos + step] == OmrMeasurePostProcessor.CLEF_OR_KEY) model++;
        }
        if (middle < .11f * g || model < .19f * g) return false;
        for (int s = -1; s <= 1; s += 2) {
            int bars = 0;
            for (int dy = Math.round(.32f * g); dy < .71f * g; dy++) {
                int row = (cy + s * dy) * w + cx;
                if (ink(gray, row, -width, width, Math.round(.75f * g))) bars++;
            }
            if (bars < .18f * g) return false;
        }
        return true;
    }
}
