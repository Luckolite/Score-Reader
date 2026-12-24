// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Read paired flat signatures when touching bowls make component counts unreliable. */
final class PairedFlatHeader {
    private PairedFlatHeader() {}

    // Half-spaces relative to the first B flat, in written order.
    private static final int[] STEPS = {0, -3, 1, -2, 2, -1, 3};

    static int count(byte[] labels, byte[] gray, int w, int h, int edge,
            float trebleTop, float trebleGap, float bassTop, float bassGap) {
        if (labels == null || gray == null || w <= 0 || h <= 0 || gray.length != (long) w*h
                || labels.length != gray.length || !(trebleGap >= 10 && trebleGap <= 36)
                || !(bassGap >= 10 && bassGap <= 36) || Math.abs(trebleGap - bassGap) > trebleGap * .12f
                || !(bassTop > trebleTop + 5 * trebleGap) || edge < 4 * trebleGap || edge >= w) return 0;
        float gap = (trebleGap + bassGap) * .5f;
        int left = Math.max(0, edge - Math.round(9 * gap));
        int right = Math.min(w - (int) Math.ceil(2 * gap), edge + Math.round(4 * gap));
        if (right <= left) return 0;
        int[] upper = read(labels, gray, w, h, edge, left, right, trebleTop, trebleGap, false);
        if (upper == null) return 0;
        int[] lower = read(labels, gray, w, h, edge, left, right, bassTop, bassGap, true);
        if (lower == null || lower.length != upper.length) return 0;
        for (int i = 0; i < upper.length; i++)
            if (Math.abs(upper[i]-lower[i]) > .35f * gap) return 0;
        return upper.length;
    }

    private static int[] read(byte[] labels, byte[] gray, int w, int h, int edge, int left,
            int right, float top, float gap, boolean bass) {
        if (!(top >= 2.1f * gap && top + 6.1f * gap < h)) return null;
        // Refit the local rule positions before measuring each spine's foot.
        int sum = 0, first = 0, previous = 0;
        int from = edge - Math.round(3.9f * gap), to = Math.min(w, edge + Math.round(.85f * gap));
        for (int i = 0; i < 5; i++) {
            float y = top + i * gap;
            int best = 0, row = 0;
            for (int j = Math.round(y - .61f * gap); j <= y + .61f * gap; j++) {
                int hits = 0;
                for (int x = from; x < to; x++) if ((gray[j*w+x] & 255) < 155) hits++;
                if (hits > best || hits == best && Math.abs(j-y) < Math.abs(row-y)) {
                    best = hits;
                    row = j;
                }
            }
            if (best < .55f * (to - from) || i > 0 && Math.abs(row-previous-gap) > .25f * gap) return null;
            if (i == 0) first = row;
            previous = row;
            sum += row;
        }
        gap = (previous-first) * .25f;
        float center = sum * .2f + (bass ? gap : 0);
        int y0 = Math.max(0, Math.round(center - 4 * gap)), y1 = Math.min(h, Math.round(center + 3 * gap));
        int[] spines = new int[STEPS.length];
        int count = 0;
        for (int x = left; x < right; x++) {
            for (int y = y0; y < y1; ) {
                int start = y, key = 0;
                while (y < y1 && (gray[y*w+x] & 255) < 155) {
                    if (labels[y*w+x] == OmrMeasurePostProcessor.CLEF_OR_KEY) key++;
                    y++;
                }
                int span = y - start;
                y++;
                if (span < 1.89f * gap || span > 3.6f * gap || key < .2f * gap) continue;
                int dx = count == 0 ? 0 : x - spines[count-1];
                if (count > 0 && dx < .46f * gap) continue;
                float pitch = center + STEPS[count] * gap * .5f;
                if (Math.abs(start + span - 1 - pitch - .68f * gap) > .26f * gap
                        || pitch - start < 1.23f * gap || !bowl(gray, w, x, pitch, gap)) continue;
                if (count == 0 && x >= edge - gap || count > 0 && dx > 1.48f * gap) return null;
                spines[count++] = x;
                if (count == STEPS.length) return spines;
                break;
            }
        }
        if (count < 3) return null;
        // A surviving prefix must not overrule a damaged final accidental.
        int last = spines[count-1];
        for (int x = last + Math.round(.5f * gap); x < Math.min(right, last + 1.5f * gap); x++) {
            int hits = 0;
            for (int y = y0; y < y1; y++)
                if (labels[y*w+x] == OmrMeasurePostProcessor.CLEF_OR_KEY && (gray[y*w+x] & 255) < 155) hits++;
            if (hits > 1.6f * gap) return null;
        }
        return java.util.Arrays.copyOf(spines, count);
    }

    private static boolean bowl(byte[] g, int w, int x, float pitch, float gap) {
        int rows = 0;
        for (int i = -3; i <= 4; i++) {
            int p = Math.round(pitch + i * .1f * gap) * w + x;
            boolean open = false, dark = false;
            for (int j = Math.round(.13f * gap); j < Math.round(.5f * gap); j++)
                if ((g[p+j] & 255) > 170) open = true;
            for (int j = Math.round(.46f * gap); j < Math.round(.84f * gap); j++)
                if ((g[p+j] & 255) < 145) dark = true;
            if (open && dark && ++rows >= 2) return true;
        }
        return false;
    }

    static boolean ledgerOwner(float bottom, float gap, float center, int right,
            float firstHead, int headLeft, float headY) {
        return center > bottom + .6f * gap && headLeft >= right
                && Math.abs(headLeft - firstHead) < .45f * gap && Math.abs(headY - center) < .45f * gap;
    }
}
