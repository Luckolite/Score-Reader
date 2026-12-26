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
        return search(gray, raw, width, cx, cy, gap);
    }

    // Segmentation already confirmed the sign. Verify its strokes on the
    // single detail raster provided for pair review.
    static boolean labeled(byte[] gray, int width, float cx, float cy, float gap) {
        return gray != null && width > 0 && gap >= 8 && gap <= 36 && cx >= 3 * gap && cx < width
                && cy >= 2 * gap && cy < gray.length / width - 2 * gap
                && search(gray, null, width, cx, cy, gap) >= 0;
    }

    private static int search(byte[] gray, byte[] raw, int width, float cx, float cy, float gap) {
        int y = Math.round(cy);
        int fallback = -1, threshold = -1;
        for (int left = Math.round(cx - gap * 1.45f); left >= cx - gap * 2.4f; left--) {
            if (!stem(gray, width, left, y, gap, -1, 165)) continue;
            for (int right = left + Math.round(.4f * gap);
                    right <= Math.min(left + .73f * gap, cx - .81f * gap); right++) {
                if (!stem(gray, width, right, y, gap, 1, 165)
                        || !bars(gray, width, left, right, y, gap, 165)) continue;
                if (raw == null) return (left + right) / 2;
                if (stem(raw, width, left, y, gap, -1, 165)
                        && stem(raw, width, right, y, gap, 1, 165)
                        && bars(raw, width, left, right, y, gap, 165)) return (left + right) / 2;
                if (fallback >= 0) continue;
                if (threshold < 0) threshold = paperThreshold(raw, width, Math.round(cx), y, gap);
                if (threshold >= 85 && threshold < 165 && stem(raw, width, left, y, gap, -1, threshold)
                        && stem(raw, width, right, y, gap, 1, threshold)
                        && bars(raw, width, left, right, y, gap, threshold))
                    fallback = (left + right) / 2;
            }
        }
        return fallback;
    }

    // Estimate paper brightness near a proved outline. Use several row maxima
    // so a single bright pixel cannot set the threshold for both crossbars.
    private static int paperThreshold(byte[] raw, int w, int x, int y, float gap) {
        int[] white = new int[9];
        for (int row = 0; row < white.length; row++) {
            int at = (y + Math.round((row - 4) * gap * .4f)) * w + x;
            for (int dx = Math.round(.8f * gap); dx <= 2.65f * gap; dx++)
                white[row] = Math.max(white[row], raw[at - dx] & 255);
        }
        java.util.Arrays.sort(white);
        return Math.min(165, Math.round(white[4] * .69f));
    }

    private static boolean stem(byte[] image, int w, int x, int y, float gap, int dir, int threshold) {
        int ink = 0, opposite = 0;
        int length = Math.round(1.55f * gap), start = Math.round(.96f * gap);
        for (int i = start; i < length; i++) {
            if ((image[(y + i * dir) * w + x] & 255) < threshold) ink++;
            if ((image[(y - i * dir) * w + x] & 255) < threshold) opposite++;
        }
        return ink >= (length - start) * .78f && opposite <= (length - start) * .38f;
    }

    private static boolean bars(byte[] image, int w, int left, int right, int y, float gap, int threshold) {
        int margin = Math.round(.24f * gap);
        for (int dir = -1; dir <= 1; dir += 2) {
            int support = 0;
            for (int i = Math.round(.27f * gap); i <= .83f * gap; i++) {
                int row = (y + i * dir) * w;
                if ((image[row + left - margin] & 255) < threshold || (image[row + right + margin] & 255) < threshold)
                    continue;
                int ink = 0;
                for (int x = left; x <= right; x++) if ((image[row + x] & 255) < threshold) ink++;
                if (ink >= (right - left + 1) * .85f) support++;
            }
            if (support < Math.max(2, Math.round(.14f * gap))) return false;
        }
        int clear = 0, mid = (left + right) / 2;
        for (int i = -Math.round(.25f * gap); i <= .25f * gap; i++)
            if ((image[(y + i) * w + mid] & 255) > threshold + 20) clear++;
        return clear >= gap * .12f;
    }
}
