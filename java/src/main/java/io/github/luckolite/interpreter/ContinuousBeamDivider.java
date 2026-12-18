// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** A long, dense beam stack can hide the gaps between stems at preview scale. */
final class ContinuousBeamDivider {
    private ContinuousBeamDivider() {}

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
                    && (left.right() - left.left()) * width > 6 * gap
                    && (right.right() - right.left()) * width > 6 * gap)
                    || left.cadenceQuarterBeats() != 0 || right.cadenceQuarterBeats() != 0) return false;
            int x = Math.round((left.right() + right.left()) * .5f * width);
            int y = Math.round(left.top() * height);
            if (x < 5 * gap || x + 5 * gap >= width || y < 0 || y + 19 * gap >= height) return false;
            int last = -1;
            for (int i = -4; i <= 4; i++) {
                int center = stack(labels, gray, raw, width, Math.round(x + i * gap), y, gap);
                // A stem can fuse two rails locally. Retry one adjacent column.
                if (center < 0)
                    center = stack(labels, gray, raw, width, Math.round(x + (i + .35f) * gap), y, gap);
                // A staff line can absorb the outer end of a rail in the mask.
                // Retry just inside that end, still requiring four source-backed bands.
                if (center < 0 && Math.abs(i) == 4)
                    center = stack(labels, gray, raw, width, Math.round(x + Math.signum(i) * 3.4f * gap), y, gap);
                if (center < 0 || last >= 0 && Math.abs(center - last) > .4f * gap) return false;
                last = center;
            }
            // A real divider should continue through the interstaff space or lower hand.
            // Check those bands separately so an interrupted bar still vetoes the join.
            for (int xx = Math.round(x - gap); xx <= x + gap; xx++) {
                for (int band = 10; band <= 14; band += 4) {
                    int dark = 0;
                    for (int yy = Math.round(y + band * gap); yy < y + (band + 4) * gap; yy++) {
                        int k = yy * width + xx;
                        if ((gray[k] & 255) < 160 || (raw[k] & 255) < 160) dark++;
                    }
                    if (dark >= gap * 1.6f) return false;
                }
            }
            return true;
        });
    }

    // Require four distinct beam bands supported by source ink all the way across.
    private static int stack(byte[] labels, byte[] gray, byte[] raw, int width, int x, int y, float gap) {
        int radius = Math.round(.23f * gap);
        int first = -1, prior = -1, runs = 0, start = -1;
        for (int row = Math.round(y + 3 * gap); row < y + 10 * gap; row++) {
            int count = 0;
            for (int xx = x - radius; xx <= x + radius; xx++) {
                int k = row * width + xx;
                if (labels[k] == OmrMeasurePostProcessor.SYMBOL && (gray[k] & 255) < 160 && (raw[k] & 255) < 160) count++;
            }
            if (count > radius) {
                if (start < 0) start = row;
            } else if (start >= 0) {
                if (row - start >= gap * .24f && row - start < gap * .75f) {
                    if (prior < 0 || start - prior < .52f * gap || start - prior > .95f * gap) {
                        runs = 0;
                        first = start;
                    }
                    prior = start;
                    if (++runs == 4) return (first + row) / 2;
                }
                start = -1;
            }
        }
        return -1;
    }
}
