// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

final class ContinuousBeamInk {
    private ContinuousBeamInk() {}

    static boolean hooks(byte[] gray, int w, int h, float x, float y, float gap,
            float otherX, float otherY, float ownerX, float ownerY) {
        float sep = otherY - y;
        if (Math.abs(x - otherX) > .15f * gap || sep < .74f * gap || sep > 1.18f * gap
                || Math.abs(ownerX - x - gap) > .26f * gap
                || y - ownerY < 1.35f * gap || y - ownerY > 5 * gap) return false;
        // The two rectangular ends face the same way, and the shaft continues
        // to a real head on the opposite side.
        int a = Math.round(x), b = Math.round(y), c = Math.round(otherY);
        int g = Math.round(gap);
        if (ownerY < 0 || a < 4 * g || a + 2 * g >= w || b < g || c + 2 * g >= h) return false;
        int stem = -1;
        for (int col = a + Math.round(.38f * gap); col <= a + .68f * gap; col++) {
            int from = Math.round(ownerY + .45f * gap), ink = 0;
            for (int row = from; row <= c; row++) if ((gray[row * w + col] & 255) < 175) ink++;
            if (ink >= .72f * (c - from + 1)) stem = col;
        }
        if (stem < 0) return false;
        for (int dy : new int[]{0, c - b}) {
            int rows = 0;
            for (int row = b + dy - g / 3; row <= b + dy + g / 3; row++) {
                int at = row * w, ink = 0;
                for (int col = a - g * 2 / 5; col <= a + g * 2 / 5; col++)
                    if ((gray[at + col] & 255) < 165) ink++;
                if (ink >= .70f * gap && (gray[at + a - g] & 255) >= 165
                        && (gray[at + a + g] & 255) >= 165) rows++;
            }
            if (rows < .42f * gap) return false;
        }
        // A third, continuous rail extends to the left beneath the hooks.
        for (int row = c + Math.round(.62f * gap); row <= c + 1.35f * gap; row++) {
            int run = 0;
            while (run < 3 * g && (gray[row * w + a - run] & 255) < 165) run++;
            if (run >= 2.3f * gap) return true;
        }
        return false;
    }

    static boolean descendingPair(int[] a, int[] b, float headX, float beamY, float gap) {
        return b != null && a[2] == 1 && b[2] == 1
                && Math.max(a[0], b[0]) <= headX - .25f * gap
                && Math.abs(a[0] - b[0]) <= .2f * gap
                && Math.min(a[1], b[1]) >= beamY
                && Math.max(a[1], b[1]) <= beamY + 1.5f * gap
                && Math.abs(a[1] - b[1]) <= gap;
    }

    static boolean spansThree(byte[] gray, byte[] raw, int w, int h, float x, float y, float g,
            int[] left, int[] middle, int[] right) {
        int first = left[0], last = right[0];
        if (first < 0 || last >= w || middle[0] - first < 1.45f*g || last - middle[0] < 1.45f*g
                || middle[0] - first > 3.4f*g || last - middle[0] > 3.4f*g) return false;
        float slope = (right[1] - left[1]) / (float)(last - first);
        if (Math.abs(slope) > .30f || Math.abs(middle[1] - left[1] - slope * (middle[0] - first)) > .36f*g)
            return false;
        int reach = Math.round(g * 1.25f);
        int length = last - first + 1;
        for (float delta : new float[]{0, -.06f, .06f}) {
            boolean top = false, bottom = false;
            int rows = 0, above = 0, below = 0;
            for (int dy = -reach; dy <= reach; dy++) {
                int count = 0;
                for (int i = first; i <= last; i++) {
                    int j = Math.round(y + dy + (i - x) * (slope + delta));
                    if (j < 0 || j >= h) return false;
                    int k = j*w + i;
                    if ((gray[k] & 255) < 135 && (raw[k] & 255) < 140) count++;
                }
                if (count < .5f * length) {
                    if (dy <= -.85f*g) top = true;
                    if (dy >= .85f*g) bottom = true;
                }
                if (count >= .88f * length) {
                    rows++;
                    if (dy < 0) above++;
                    if (dy > 0) below++;
                }
            }
            if (top && bottom && rows >= g && above >= .3f*g && below >= .3f*g) return true;
        }
        return false;
    }
}
