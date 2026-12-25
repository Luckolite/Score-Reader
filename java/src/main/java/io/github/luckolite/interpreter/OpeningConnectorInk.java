// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A heavy opening column and a separate, parallel staff bar. */
final class OpeningConnectorInk {
    static boolean covers(byte[] ink, int w, int h, float left, float bottom, float gap, float px) {
        if (ink == null || ink.length != (long) w * h || !(gap >= 8 && gap <= 40 && left >= 0
                && left <= w * .18f && px >= left && px < left + 2.2f * gap
                && bottom > 4.2f * gap && bottom + 1.9f * gap < h && left + 5 * gap < w)) return false;
        int top = Math.round(bottom - 3.9f * gap), end = Math.round(bottom + 1.8f * gap);
        int thickness = 0, outer = -1;
        for (int x = Math.round(left); x < left + 2.3f * gap; x++) {
            int filled = 0;
            for (int y = top; y <= end; y++) if ((ink[y * w + x] & 255) < 150) filled++;
            if (filled > (end - top) * .94f) {
                thickness++;
                if (outer >= 0 && x > outer + .33f * gap && x < outer + 1.25f * gap
                        && px < x + .33f * gap && px >= outer - .82f * gap) return true;
            } else {
                if (thickness >= .38f * gap && thickness <= gap) outer = x - 1;
                thickness = 0;
            }
        }
        return false;
    }

    // A fleck entirely between two staff rules cannot supply a natural's two projecting strokes.
    static boolean fleck(byte[] ink, int w, int h, float px, float py, float gap) {
        if (ink == null || ink.length != (long) w * h || !(gap >= 10 && gap <= 30 && px > 3 * gap
                && px < w && py > 2 * gap && py + 2 * gap < h)) return false;
        int left = Math.round(px - 2.04f * gap), right = Math.round(px - .88f * gap);
        for (int dir : new int[]{-1, 1}) {
            int rows = 0;
            for (int dy = Math.round(.8f * gap); dy <= 1.18f * gap; dy++) {
                int row = (Math.round(py) + dir * dy) * w;
                int n = 0;
                for (int x = left; x <= right; x++) if ((ink[row + x] & 255) < 190) n++;
                if (n > 3) return false;
                if (n != 0) rows++;
            }
            if (rows > .32f * gap) return false;
        }
        int first = right, last = left;
        for (int y = Math.round(py - .20f * gap); y <= py + .20f * gap; y++)
            for (int x = left; x <= right; x++) if ((ink[y * w + x] & 255) < 180) {
                first = Math.min(first, x);
                last = Math.max(last, x);
            }
        return last >= first && last - first < .37f * gap;
    }
}
