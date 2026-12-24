// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Require a narrow, labelled shaft for an isolated unclassified patch. */
final class SingleStemInk {
    private SingleStemInk() {}

    static boolean supports(byte[] labels, byte[] ink, int w, int h, int center, float gap) {
        return supports(labels, ink, w, h, center, gap, false);
    }

    static boolean supportsContact(byte[] labels, byte[] ink, int w, int h, int center, float gap) {
        return supports(labels, ink, w, h, center, gap, true);
    }

    private static boolean supports(byte[] labels, byte[] ink, int w, int h, int center, float gap,
            boolean contact) {
        int x = center % w, y = center / w;
        int margin = Math.round(1.15f * gap);
        if (x < margin || x + margin >= w || y < margin || y + margin >= h) return false;
        // Beam blocks occasionally resemble two contiguous filled ovals.
        for (int side = -1; side <= 1; side += 2) {
            int p = center + side * Math.round(.96f * gap);
            int dark = 0, reach = Math.round(.44f * gap);
            for (int dy = -reach; dy <= reach; dy++)
                if ((ink[p + dy * w] & 255) < 145 && labels[p + dy * w] == OmrMeasurePostProcessor.SYMBOL)
                    dark++;
            if (dark > .47f * gap) return false;
        }
        int dx = Math.round(.35f * gap);
        for (int dir = -1; dir <= 1; dir += 2) {
            for (int col = dx; col <= .77f * gap; col++) {
                int stem = 0, narrow = 0, drift = 0;
                for (int dy = 0; dy <= 2.65f * gap; dy++) {
                    int row = y - dir * dy;
                    if (row < 0 || row >= h) break;
                    int p = row * w + x + dir * col + drift;
                    if ((ink[p] & 255) >= 170) {
                        if (contact && dy <= .15f * gap && (ink[p] & 255) < 205) continue;
                        // A lightly skewed stem can cross one pixel column.
                        // Follow it only through a fully inked corner with
                        // a labelled continuation, never across a white gap.
                        if (contact || drift != 0 || stem < .48f * gap || narrow < .20f * gap) break;
                        boolean left = continues(labels, ink, p - 1, dir * w);
                        boolean right = continues(labels, ink, p + 1, dir * w);
                        if (left == right) break;
                        drift = left ? -1 : 1;
                        p += drift;
                        if (p % w < dx || p % w + dx >= w) break;
                    }
                    if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST) {
                        stem++;
                        if ((ink[p - dx] & 255) > 165 && (ink[p + dx] & 255) > 165) narrow++;
                    }
                }
                if (stem > 1.1f * gap && narrow > .46f * gap
                        && (!contact || !oppositeOwner(labels, w, h, x + dir * col, y, gap, dir))) return true;
            }
        }
        return false;
    }

    private static boolean continues(byte[] labels, byte[] ink, int p, int previous) {
        return labels[p] == OmrMeasurePostProcessor.STEM_OR_REST
                && labels[p + previous] == OmrMeasurePostProcessor.STEM_OR_REST
                && (ink[p] & 255) < 150 && (ink[p + previous] & 255) < 150;
    }

    // A beam tip at the opposite end of a labelled head is not another head.
    private static boolean oppositeOwner(byte[] labels, int w, int h, int x, int y, float gap, int dir) {
        for (int t = Math.round(2.5f * gap); t <= 4.3f * gap; t++) {
            int row = y - dir * t;
            if (row < 0 || row >= h) break;
            for (int k = 0; k <= gap; k++) {
                int u = x + dir * k;
                if (u < 0 || u >= w) break;
                if (labels[row*w+u] == OmrMeasurePostProcessor.NOTEHEAD) return true;
            }
        }
        return false;
    }
}
