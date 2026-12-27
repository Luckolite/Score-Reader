// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Source contours for a straight one over a four whose crossbar can coincide with a staff rail. */
final class OpenQuarterMeterContour {
    private OpenQuarterMeterContour() {}

    static boolean proves(byte[] gray, int width, MeterChangeDetector.Crop crop) {
        float gap = crop.gap();
        if (gap < 7f || crop.right() - crop.left() < 1.35f * gap) return false;
        var oneUpper = band(gray, width, crop, 0, .16f, .90f, false);
        var oneLower = band(gray, width, crop, 0, 1.13f, 1.87f, false);
        if (!oneUpper.enough(.69f) || !oneLower.enough(.78f)
                || Math.max(oneUpper.max, oneLower.max) - Math.min(oneUpper.min, oneLower.min) >= .26f) {
            return false;
        }
        var diagonal = band(gray, width, crop, 1, .16f, .90f, false);
        var split = band(gray, width, crop, 1, 1.13f, 1.87f, true);
        float upright = split.rightSum / Math.max(1, split.valid);
        return diagonal.enough(.72f) && split.enough(.72f)
                && !diagonal.reversed && !split.reversed
                && diagonal.first - diagonal.last >= .20f && split.first - split.last >= .21f
                && split.first <= diagonal.last + .13f && diagonal.last - split.first <= .52f
                && split.rightMax - split.rightMin <= .17f
                && upright - diagonal.first > -.08f && upright - diagonal.first < .62f;
    }

    private static Band band(byte[] gray, int width, MeterChangeDetector.Crop crop, int half,
            float start, float end, boolean split) {
        float gap = crop.gap();
        float top = crop.firstLine() + 2 * half * gap;
        int firstRow = Math.max(crop.top(), (int) Math.ceil(top + start * gap));
        int lastRow = Math.min(crop.bottom() - 1, (int) Math.floor(top + end * gap));
        int minimum = Math.max(1, Math.round(.10f * gap));
        var evidence = new Band();
        for (int y = firstRow; y <= lastRow; y++) {
            float phase = (y - top) / gap;
            if (Math.abs(phase - Math.round(phase)) < .14f) continue;
            evidence.total++;
            int runs = 0;
            float left = 0, right = 0, leftWidth = 0, rightWidth = 0;
            for (int x = crop.left(); x < crop.right();) {
                if ((gray[y * width + x] & 255) >= 150) {
                    x++;
                    continue;
                }
                int ink = x++;
                while (x < crop.right() && (gray[y * width + x] & 255) < 150) x++;
                if (x - ink < minimum) continue;
                float center = (ink + .5f * (x - ink - 1) - crop.left()) / gap;
                if (++runs == 1) {
                    left = center;
                    leftWidth = (x - ink) / gap;
                } else if (runs == 2) {
                    right = center;
                    rightWidth = (x - ink) / gap;
                } else break;
            }
            float minLeft = half == 0 ? .14f : .12f;
            float maxLeft = !split && half == 1 ? .63f : .70f;
            if (leftWidth < minLeft || leftWidth > maxLeft) continue;
            if (split) {
                if (runs != 2 || rightWidth < .10f || rightWidth > .48f
                        || right - left < .45f || right - left > 1.75f) continue;
            } else if (runs != 1) continue;
            evidence.add(left, right);
        }
        return evidence;
    }

    private static final class Band {
        int total, valid;
        float first, last, min = Float.POSITIVE_INFINITY, max = Float.NEGATIVE_INFINITY;
        float rightMin = Float.POSITIVE_INFINITY, rightMax = Float.NEGATIVE_INFINITY, rightSum;
        boolean reversed;

        void add(float left, float right) {
            if (valid == 0) first = left;
            else if (left - last > .15f) reversed = true;
            last = left;
            min = Math.min(min, left);
            max = Math.max(max, left);
            rightMin = Math.min(rightMin, right);
            rightMax = Math.max(rightMax, right);
            rightSum += right;
            valid++;
        }

        boolean enough(float fraction) {
            return valid >= 3 && valid >= total * fraction;
        }
    }
}
