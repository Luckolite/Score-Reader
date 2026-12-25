// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** An old quarter rest has two short, opposed hooks on adjacent spaces. */
final class QuarterHookPair {
    static boolean lobe(byte[] ink, int w, int h, float x, float y, float gap, int direction) {
        if (ink == null || ink.length != (long) w * h || !(gap >= 12 && gap <= 36
                && x > gap && x + gap < w && y > gap && y + gap < h)
                || Math.abs(direction) != 1) return false;
        int center = 0, inner = 0, outer = 0;
        int reach = Math.round(.61f * gap), start = Math.round(.29f * gap);
        for (int dy = -Math.round(.15f * gap); dy <= .15f * gap; dy++) {
            int offset = (Math.round(y) + dy) * w + Math.round(x);
            for (int dx = -reach; dx <= reach; dx++) {
                if ((ink[offset + dx * direction] & 255) > 160) continue;
                if (dx >= start) inner++;
                else if (dx <= -start) outer++;
                else center++;
            }
        }
        return center > gap * gap * .055f && inner > gap * gap * .034f
                && outer < gap * gap * .035f && inner > 2 * outer;
    }
}
