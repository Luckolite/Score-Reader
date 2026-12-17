// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A natural has two offset stems joined by two short bars, even on a staff rule. */
final class PrintedNaturalStrokes {
    private PrintedNaturalStrokes() {}

    static int find(byte[] gray, byte[] raw, int width, int height, float cx, float cy, float gap) {
        if (gray == null || raw == null || raw == gray || gray.length != raw.length
                || gray.length != (long) width * height || !(gap >= 8 && gap <= 36)
                || !(cx >= 3 * gap && cx < width && cy >= 2 * gap && cy < height - 2 * gap)) return -1;
        int y = Math.round(cy);
        for (int left = Math.round(cx - gap * 1.45f); left >= cx - gap * 2.4f; left--) {
            if (!stem(gray, width, left, y, gap, -1)) continue;
            for (int right = left + Math.round(.4f * gap);
                    right <= Math.min(left + .73f * gap, cx - .81f * gap); right++) {
                if (!stem(gray, width, right, y, gap, 1)
                        || !stem(raw, width, left, y, gap, -1) || !stem(raw, width, right, y, gap, 1)) continue;
                if (bars(gray, width, left, right, y, gap) && bars(raw, width, left, right, y, gap))
                    return (left + right) / 2;
            }
        }
        return -1;
    }

    private static boolean stem(byte[] image, int w, int x, int y, float gap, int dir) {
        int ink = 0, opposite = 0;
        int length = Math.round(1.55f * gap), start = Math.round(.96f * gap);
        for (int i = start; i < length; i++) {
            if ((image[(y + i * dir) * w + x] & 255) < 165) ink++;
            if ((image[(y - i * dir) * w + x] & 255) < 165) opposite++;
        }
        return ink >= (length - start) * .78f && opposite <= (length - start) * .38f;
    }

    private static boolean bars(byte[] image, int w, int left, int right, int y, float gap) {
        int margin = Math.round(.24f * gap);
        for (int dir = -1; dir <= 1; dir += 2) {
            int support = 0;
            for (int i = Math.round(.27f * gap); i <= .83f * gap; i++) {
                int row = (y + i * dir) * w;
                if ((image[row + left - margin] & 255) < 165 || (image[row + right + margin] & 255) < 165)
                    continue;
                int ink = 0;
                for (int x = left; x <= right; x++) if ((image[row + x] & 255) < 165) ink++;
                if (ink >= (right - left + 1) * .85f) support++;
            }
            if (support < Math.max(2, Math.round(.14f * gap))) return false;
        }
        int clear = 0, mid = (left + right) / 2;
        for (int i = -Math.round(.25f * gap); i <= .25f * gap; i++)
            if ((image[(y + i) * w + mid] & 255) > 185) clear++;
        return clear >= gap * .12f;
    }
}
