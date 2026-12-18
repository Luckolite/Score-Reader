// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Reject a phantom bar only when independently beamed hands cross the same seam. */
final class PairedBeamDivider {
    private PairedBeamDivider() {}

    static List<MeasureRegion> join(List<MeasureRegion> measures,
            byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (labels == null || gray == null || raw == null || width <= 0 || height <= 0
                || labels.length != (long) width * height || gray.length != labels.length
                || raw.length != labels.length) return measures;
        return MeasureRegion.joinAdjacentPairs(measures, (left, right) -> {
            float gap = (left.bottom() - left.top()) * height / 20;
            float seam = (right.left() - left.right()) * width;
            if (!(gap >= 8 && gap <= 32 && seam > .55f * gap && seam < 1.6f * gap
                    && Math.abs(left.top() - right.top()) * height < gap * .25f
                    && Math.abs(left.bottom() - right.bottom()) * height < gap * .25f
                    && (left.right() - left.left()) * width > 5 * gap
                    && (right.right() - right.left()) * width > 5 * gap)
                    || left.cadenceQuarterBeats() != 0 || right.cadenceQuarterBeats() != 0) return false;
            int x = Math.round((left.right() + right.left()) * .5f * width);
            int y = Math.round(left.top() * height);
            if (x < 3 * gap || x + 3 * gap >= width || y < 0 || y + 21 * gap >= height) return false;
            // Even a partial divider in either staff or a continuous interstaff stroke vetoes the join.
            for (int xx = Math.round(x - .8f * gap); xx <= x + .8f * gap; xx++) {
                int bars = 0, stroke = 0;
                for (int yy = y; yy < y + 20 * gap; yy++) {
                    int i = yy * width + xx;
                    if (labels[i] == OmrMeasurePostProcessor.STEM_OR_REST && ++bars >= 2 * gap) return false;
                    if (yy >= y + 9 * gap && yy <= y + 13 * gap
                            && ((gray[i] & 255) < 160 || (raw[i] & 255) < 160)) {
                        if (++stroke >= 2 * gap) return false;
                    } else stroke = 0;
                }
            }
            int top = -1, bottom = -1;
            for (int i = -4; i <= 4; i++) {
                int col = Math.round(x + i * .2f * gap);
                int a = beam(labels, gray, raw, width, col, y, gap, 5, 10, true);
                int b = beam(labels, gray, raw, width, col, y, gap, 15, 20, false);
                if (a < 0 || b < 0 || top >= 0 && (Math.abs(a - top) > .28f * gap
                        || Math.abs(b - bottom) > .28f * gap)) return false;
                top = a;
                bottom = b;
            }
            return true;
        });
    }

    private static int beam(byte[] labels, byte[] gray, byte[] raw, int w, int x, int y, float gap,
            int first, int last, boolean pair) {
        int radius = Math.round(.12f * gap);
        int start = -1, prior = -1;
        for (int row = Math.round(y + first * gap); row < y + last * gap; row++) {
            int ink = 0;
            for (int xx = x - radius; xx <= x + radius; xx++) {
                int i = row * w + xx;
                if (labels[i] == OmrMeasurePostProcessor.SYMBOL && (gray[i] & 255) < 170 && (raw[i] & 255) < 170) ink++;
            }
            if (ink > radius) {
                if (start < 0) start = row;
            } else if (start >= 0) {
                if (row - start >= .52f * gap && row - start <= 1.08f * gap) {
                    int center = (start + row) / 2;
                    if (!pair || prior >= 0 && center - prior >= .85f * gap
                            && center - prior <= 1.35f * gap) return center;
                    prior = center;
                }
                start = -1;
            }
        }
        return -1;
    }
}
