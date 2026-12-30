// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Reject horizontal staff-rule edges as evidence that a pale flag touches its stem. */
final class FlagRootStaffRule {
    static boolean matches(
            byte[] gray, int width, int height, int y, int stemX, float gap, int threshold) {
        if (gray == null || gap < 4) return false;
        int radius = Math.max(1, (int) Math.floor(gap * .08f));
        int near = Math.round(gap * 2), far = Math.round(gap * 4);
        int firstRow = Math.max(0, y - radius), lastRow = Math.min(height - 1, y + radius);
        int minimumSamples = Math.max(6, Math.round(gap));
        for (int direction = -1; direction <= 1; direction += 2) {
            long start = Math.max(0, direction < 0 ? (long) stemX - far : (long) stemX + near);
            long end = Math.min(width - 1L, direction < 0 ? (long) stemX - near : (long) stemX + far);
            if (end - start + 1 < minimumSamples) return false;
            float required = (end - start + 1) * .85f;
            int hits = 0;
            for (int x = (int) start; x <= (int) end; x++) {
                for (int row = firstRow, pixel = firstRow * width + x;
                        row <= lastRow; row++, pixel += width) {
                    if ((gray[pixel] & 255) > threshold) continue;
                    hits++;
                    break;
                }
                if (hits >= required) break;
                if (hits + ((int) end - x) < required) return false;
            }
        }
        return true;
    }

    // A broad stem and separate staff fringes can satisfy the aggregate row
    // counts without a hook. Look for an uninterrupted stretch beyond the shaft.
    static boolean independentHook(byte[] gray, byte[] labels, int width, int height, int x,
            int end, boolean upward, float gap, int threshold) {
        int left = x + (int) Math.ceil(gap * .60f);
        int right = Math.min(width - 1, x + Math.round(gap * 1.5f));
        int need = Math.max(2, Math.round(gap * .22f));
        int run = 0, ruleRows = 0;
        for (int i = 0; i <= Math.round(2.3f * gap); i++) {
            int y = end + (upward ? i : -i);
            if (y < 0 || y >= height) break;
            int span = 0;
            for (int p = y * width + left; p <= y * width + right; p++) {
                if ((gray[p] & 255) > threshold
                        || labels != null && labels[p] == OmrMeasurePostProcessor.NOTEHEAD) span = 0;
                else if (++span >= 2) break;
            }
            if (span < 2) run = 0;
            else if (matches(gray, width, height, y, x, gap, threshold)) {
                ruleRows++;
                run = 0;
            } else if (++run >= need) return true;
        }
        return ruleRows < need;
    }
}
