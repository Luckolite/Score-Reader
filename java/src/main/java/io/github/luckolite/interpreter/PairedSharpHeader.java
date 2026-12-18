// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A detached G-clef tail and split sharp crossbars can survive in different mask pieces. */
final class PairedSharpHeader {
    private PairedSharpHeader() {}

    // Staff spaces from the top line in printed treble order.
    private static final float[] STEPS = {0, 1.5f, -.5f, 1, 2.5f, .5f, 2};

    record Run(int start, int end, int fifths) {}

    static Run read(byte[] labels, byte[] gray, int width, int height, float top, float gap) {
        if (gray == null || labels == null || gray.length != (long) width * height
                || labels.length != gray.length || !(gap >= 8 && gap <= 36)
                || !(top >= 2 * gap && top + 6 * gap < height)) return null;
        int best = 0;
        Run result = null;
        int stride = Math.max(1, Math.round(.12f * gap));
        for (int x = Math.round(4 * gap); x < Math.min(width * .22f, width - 9 * gap); x += stride) {
            int first = crossbars(labels, gray, width, x, top, gap);
            if (first < 50 || !treble(labels, gray, width, x, top, gap)) continue;
            for (int scale = 16; scale <= 24; scale++) {
                float spacing = gap * scale / 20;
                int count = 1, sum = first, weak = 0;
                for (; count < STEPS.length; count++) {
                    int quality = crossbars(labels, gray, width, x + spacing * count,
                            top + STEPS[count] * gap, gap);
                    if (quality == 0 || quality < 50 && ++weak > 1) break;
                    sum += quality;
                }
                if (count >= 4 && sum > best) {
                    best = sum;
                    result = new Run(Math.round(x - gap * .55f),
                            Math.round(x + spacing * (count - 1) + gap * .55f), count);
                }
            }
        }
        return result;
    }

    private static int crossbars(byte[] labels, byte[] gray, int width, float x, float y, float gap) {
        int a = band(labels, gray, width, x, y - .36f * gap, gap);
        if (a == 0) return 0;
        int b = band(labels, gray, width, x, y + .36f * gap, gap);
        return b == 0 ? 0 : (a + b) / 2;
    }

    private static int band(byte[] labels, byte[] gray, int width, float x, float y, float gap) {
        int left = Math.round(x - .35f * gap), right = Math.round(x + .35f * gap);
        int max = 0;
        for (int j = -2; j <= 2; j++) {
            int offset = Math.round(y + j * gap * .09f) * width;
            int ink = 0, mask = 0;
            for (int i = offset + left; i <= offset + right; i++) {
                if ((gray[i] & 255) < 162) ink++;
                if (labels[i] == OmrMeasurePostProcessor.CLEF_OR_KEY) mask++;
            }
            int n = right - left + 1;
            if (ink * 3 >= n && mask * 6 >= n) max = Math.max(max, 50 * (ink + mask) / n);
        }
        return max;
    }

    private static boolean treble(byte[] labels, byte[] gray, int width, float x, float top, float gap) {
        // Require the ascending loop, the lower curl and the descending bulb in one column.
        for (float shift = 1.7f; shift <= 2.5f; shift += .2f) {
            float center = x - shift * gap;
            if (band(labels, gray, width, center + .43f * gap, top - .6f * gap, gap) > 0
                    && band(labels, gray, width, center - .55f * gap, top + 1.65f * gap, gap) > 0
                    && band(labels, gray, width, center + .2f * gap, top + 2.3f * gap, gap) > 0
                    && band(labels, gray, width, center - .5f * gap, top + 4.95f * gap, gap) > 0)
                return true;
        }
        return false;
    }

    // The same two signs must appear in both clefs, with bass a space lower.
    static Run pair(byte[] labels, byte[] gray, int width, int height, float top, float gap,
            float lower, float bassGap) {
        if (gray == null || labels == null || gray.length != (long) width * height
                || labels.length != gray.length || !(gap >= 8 && gap <= 36)
                || !(top >= 2 * gap && lower > top + 7 * gap && lower + 6 * gap < height)
                || !(bassGap >= .88f * gap && bassGap <= 1.12f * gap)) return null;
        int stride = Math.max(1, Math.round(.1f * gap));
        for (int x = Math.round(4 * gap); x < Math.min(width * .22f, width - 7 * gap); x += stride) {
            int first = crossbars(labels, gray, width, x, top, gap);
            if (first < 56) continue;
            int bass = crossbars(labels, gray, width, x, lower + bassGap, bassGap);
            if (bass < 56) continue;
            boolean aligned = treble(labels, gray, width, x, top, gap);
            // A small top-line shift can clip the G-clef loop or tail. Allow the
            // whole clef to move together only with four strong sharp readings.
            // Keep all key centers and the longer-key veto on the original frame.
            if (!aligned && (first < 75 || bass < 75
                    || !treble(labels, gray, width, x, top - .1f * gap, gap)
                    && !treble(labels, gray, width, x, top + .1f * gap, gap))) continue;
            for (int s = 17; s <= 23; s++) {
                float dx = s * gap / 20;
                int minimum = aligned ? 55 : 75;
                if (crossbars(labels, gray, width, x + dx, top + 1.5f * gap, gap) < minimum
                        || crossbars(labels, gray, width, x + dx, lower + 2.5f * bassGap, bassGap) < minimum)
                    continue;
                // A third sharp can be split across the staff rule. Veto even one
                // readable suffix in either row over the plausible spacing range.
                boolean longer = false;
                for (float step = 1.45f; step <= 2.65f; step += .15f) {
                    float next = x + step * gap;
                    if (crossbars(labels, gray, width, next, top - .5f * gap, gap) != 0
                            || crossbars(labels, gray, width, next, lower + .5f * bassGap, bassGap) != 0) {
                        longer = true;
                        break;
                    }
                }
                if (longer) continue;
                return new Run(Math.round(x - .55f * gap), Math.round(x + dx + .55f * gap), 2);
            }
        }
        return null;
    }
}
