// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Reads closed counters where the denominator ink descends below the last staff rule. */
final class ExtendedMeterCounters {
    private static final int[] PAPER_THRESHOLDS = {140, 175, 195};

    private record Pocket(float x, float y, int area) {
        Pocket join(Pocket other) {
            int combined = area + other.area;
            return new Pocket((x * area + other.x * other.area) / combined,
                    (y * area + other.y * other.area) / combined, combined);
        }
    }

    private ExtendedMeterCounters() {}

    static boolean sixEight(byte[] gray, int width, int height, float anchor, float first, float gap) {
        int left = Math.round(anchor - .55f * gap), right = Math.round(anchor + 2.55f * gap);
        int top = Math.round(first - .65f * gap), bottom = Math.round(first + 5.75f * gap);
        if (left < 0 || right > width || top < 0 || bottom > height || gap < 6 || gap > 32) return false;
        int w = right - left, h = bottom - top;
        var flood = new MeterCounterFlood(w, h);
        for (int threshold : PAPER_THRESHOLDS) {
            var pockets = enclosed(gray, width, left, top, w, h, threshold, first - top, gap, flood);
            if (!sixAboveEight(pockets, gap)) return false;
        }
        return true;
    }

    private static List<Pocket> enclosed(byte[] gray, int width, int left, int top, int w, int h,
            int threshold, float first, float gap, MeterCounterFlood flood) {
        int stride = w + 2;
        var mask = new byte[stride * (h + 2)];
        for (int y = 0; y < h; y++) {
            int row = (top + y) * width + left;
            int target = (y + 1) * stride + 1;
            for (int x = 0; x < w; x++)
                mask[target + x] = (byte) ((gray[row + x] & 255) >= threshold ? 1 : 0);
        }
        var result = new ArrayList<Pocket>();
        for (int y = 1; y <= h; y++) {
            for (int x = 1; x <= w; x++) {
                int index = y * stride + x;
                if (mask[index] == 0) continue;
                flood.drain(mask, stride, index);
                int area = flood.area;
                if (area < .055f * gap * gap || area > 1.6f * gap * gap) continue;
                int sumX = 0, sumY = 0;
                boolean exterior = false;
                for (int i = 0; i < flood.boundCount; i += 2) {
                    int lo = flood.runBounds[i], hi = flood.runBounds[i + 1];
                    int row = lo / stride - 1, start = lo % stride - 1, end = hi % stride - 1;
                    exterior |= start == 0 || end == w - 1 || row == 0 || row == h - 1;
                    int length = end - start + 1;
                    sumX += (start + end) * length;
                    sumY += row * length;
                }
                if (!exterior)
                    result.add(new Pocket(sumX / (2f * area * gap), (sumY / (float) area - first) / gap, area));
            }
        }
        return result;
    }

    private static boolean sixAboveEight(List<Pocket> pockets, float gap) {
        Pocket crown = null, alternate = null, waist = null, bottom = null;
        float unitArea = gap * gap;
        for (var pocket : pockets) {
            if (pocket.y >= .75f && pocket.y <= 1.8f) {
                if (crown == null || pocket.area > crown.area) {
                    alternate = crown;
                    crown = pocket;
                } else if (alternate == null || pocket.area > alternate.area) {
                    alternate = pocket;
                }
            }
            if (pocket.y >= 2.2f && pocket.y <= 3.5f && (waist == null || pocket.area > waist.area))
                waist = pocket;
            if (pocket.y >= 4.15f && pocket.y <= 4.85f
                    && pocket.area >= .35f * unitArea && pocket.area <= 1.35f * unitArea) {
                if (bottom != null) return false;
                bottom = pocket;
            }
        }
        if (crown == null || waist == null || bottom == null || crown.area < .15f * unitArea
                || alternate != null && alternate.area > .45f * crown.area) return false;
        // The fourth rule can divide the upper counter of the lowered eight.
        for (var pocket : pockets) {
            if (pocket.y >= 2.2f && pocket.y <= 3.5f && (pocket.y - 3) * (waist.y - 3) < 0
                    && Math.abs(pocket.y - waist.y) <= .65f && Math.abs(pocket.x - waist.x) <= .22f) {
                waist = waist.join(pocket);
                break;
            }
        }
        return waist.area >= .22f * unitArea && Math.abs(bottom.x - waist.x) <= .48f
                && crown.x - waist.x >= .18f;
    }
}
