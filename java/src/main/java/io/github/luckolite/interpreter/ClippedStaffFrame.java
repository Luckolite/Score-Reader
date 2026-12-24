// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Reconstruct a staff frame when the photograph ends inside the last space. */
final class ClippedStaffFrame {
    private ClippedStaffFrame() {}

    record Frame(float top, float bottom, float gap, float slope) {
        float localBottom(byte[] gray, int w, int h, float x) {
            float predicted = bottom + slope * (x - w * .5f);
            // A five-line local fit can slip by a full space when only three
            // rules remain visible. Refine the phase against the upper rules.
            int radius = Math.round(.35f * gap);
            int left = Math.max(0, Math.round(x - 2.8f * gap));
            int right = Math.min(w - 1, Math.round(x + 2.8f * gap));
            float offset = 0;
            int matches = 0;
            for (int k = 4; k >= 2; k--) {
                float expected = predicted - k * gap;
                int center = Math.round(expected);
                if (center - radius < 0 || center + radius >= h) continue;
                int sum = 0, mass = 0;
                for (int y = center - radius; y <= center + radius; y++) {
                    int dark = 0;
                    for (int i = left; i <= right; i++) if ((gray[y * w + i] & 255) < 165) dark++;
                    if (dark <= .44f * (right - left)) continue;
                    sum += dark * (y - center);
                    mass += dark;
                }
                if (mass > 0) {
                    offset += center - expected + (float) sum / mass;
                    matches++;
                }
            }
            return matches >= 2 ? predicted + offset / matches : predicted;
        }
    }

    static Frame detect(byte[] gray, int w, int h, float gap) {
        if (gray == null || gray.length != (long) w * h || !(gap >= 10 && gap <= 36)
                || h < 10 * gap || w < 32 * gap) return null;
        int half = Math.round(gap * 2.4f);
        int firstY = h - Math.round(5.4f * gap);
        float[] positions = new float[11], tops = new float[11], bottom = new float[11];
        int count = 0;
        float[] lines = new float[10];
        for (int sector = 1; sector <= positions.length; sector++) {
            int center = sector * w / 12, start = -1, n = 0;
            for (int y = firstY; y <= h; y++) {
                int dark = 0;
                if (y < h) for (int x = center - half; x <= center + half; x++)
                    if ((gray[y * w + x] & 255) < 165) dark++;
                if (dark > 1.08f * half) {
                    if (start < 0) start = y;
                } else if (start >= 0) {
                    if (y - start <= .4f * gap && n < lines.length) lines[n++] = (start + y - 1) * .5f;
                    start = -1;
                }
            }
            for (int j = 0; j <= n - 4; j++) {
                float pitch = (lines[j + 3] - lines[j]) / 3;
                if (Math.abs(pitch - gap) > .13f * gap || h - lines[j + 3] > pitch * 1.1f
                        || Math.abs(lines[j + 1] - lines[j] - pitch) > .13f * pitch
                        || Math.abs(lines[j + 2] - lines[j] - 2 * pitch) > .13f * pitch) continue;
                if (count > 0 && Math.abs(lines[j] - tops[count - 1]) >
                        .035f * (center - w * .5f - positions[count - 1]) + .12f * gap) continue;
                if (count >= 4) {
                    float slope = (tops[count - 1] - tops[0]) / (positions[count - 1] - positions[0]);
                    float expected = tops[count - 1] + (center - w * .5f - positions[count - 1]) * slope;
                    if (Math.abs(lines[j] - expected) > .33f * gap) continue;
                }
                positions[count] = center - w * .5f;
                tops[count] = lines[j];
                bottom[count++] = lines[j] + 4 * pitch;
                break;
            }
        }
        if (count < 5 || positions[count - 1] - positions[0] < .4f * w) return null;
        double sx = 0, sy = 0, sxx = 0, sxy = 0, sum = 0;
        for (int i = 0; i < count; i++) {
            float x = positions[i], y = tops[i];
            sx += x;
            sy += y;
            sxy += x * y;
            sxx += x * x;
            sum += bottom[i] - y;
        }
        float slope = (float) ((count * sxy - sx * sy) / (count * sxx - sx * sx));
        float top = (float) ((sy - slope * sx) / count);
        float step = (float) (sum / (4 * count));
        float base = top + 4 * step;
        if (Math.abs(slope) > .04f || base < h - .15f * gap || base > h + 1.35f * gap) return null;
        for (int i = 0; i < count; i++)
            if (Math.abs(tops[i] - top - positions[i] * slope) > .22f * step
                    || Math.abs(bottom[i] - base - positions[i] * slope) > .26f * step) return null;
        return new Frame(top, base, step, slope);
    }
}
