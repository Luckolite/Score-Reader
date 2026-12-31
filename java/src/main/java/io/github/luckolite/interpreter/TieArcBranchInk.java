// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A letter's arch continues into outward stems; a tie's interior has a thin detached contour. */
final class TieArcBranchInk {
    private TieArcBranchInk() {}

    /** A detached head shoulder and a straight sloping rule are two strokes.
     * A fit across the jump must not count the rule as the returning bow. */
    static boolean jumpsToRule(float[] centers, int span, float gap) {
        if (span < 2 * gap || span > 5 * gap || gap < 8 || centers.length < 20) return false;
        int first = -1, last = -1, left = -1, right = -1;
        for (int i = 0; i < centers.length; i++) {
            if (!Float.isFinite(centers[i])) continue;
            if (last >= 0 && Math.abs(centers[i] - centers[last]) >= .35f * gap) {
                if (left >= 0 || (i - last) * span > .65f * gap * centers.length) return false;
                left = last;
                right = i;
            }
            if (first < 0) first = i;
            last = i;
        }
        if (left < 0) return false;
        if (left - first > last - right) last = left;
        else first = right;
        if (last - first < .58f * centers.length) return false;
        float slope = (centers[last] - centers[first]) / (last - first);
        int visible = 0;
        for (int i = first; i <= last; i++) {
            if (!Float.isFinite(centers[i])) continue;
            if (Math.abs(centers[i] - centers[first] - slope * (i - first)) > .075f * gap) return false;
            visible++;
        }
        return visible >= .56f * centers.length;
    }

    /** Adjacent samples can refer to the same pixel column on a compact tie.
     * A jump between disconnected ridges cannot supply a returning shoulder. */
    static boolean changesStroke(byte[] ink, int width, int left, int right, float[] centers, float gap) {
        int span = right - left;
        // At ten pixels per space or less the usual tenth-space tolerance
        // rounds to a single pixel, shared by many points on the fitted arc.
        if (!(gap >= 4 && gap <= 10) || left < 0 || right >= width
                || span > 5 * gap || span <= 0 || centers.length <= span) return false;
        float limit = Math.max(2, .32f * gap);
        int previous = -3, narrow = 0;
        int edge = Math.max(1, Math.round(gap * .32f));
        float last = Float.NaN;
        for (int i = 0; i < centers.length; i++) {
            if (!Float.isFinite(centers[i])) continue;
            int x = Math.round((i + .5f) * span / centers.length);
            if (x <= previous + 1 && Math.abs(centers[i] - last) >= (x == previous ? 1.5f : limit)) return true;
            if (x == previous + 2 && Math.abs(centers[i] - last) >= 2 * limit) return true;
            if (span < gap && x != previous) {
                int y = Math.round(centers[i]);
                if (y >= edge && y < ink.length / width - edge) {
                    int at = y * width + left + x;
                    int paper = Math.min(ink[at - edge * width] & 255, ink[at + edge * width] & 255);
                    if (paper >= 165 && paper >= (ink[at] & 255) + 24) narrow++;
                }
            }
            last = centers[i];
            previous = x;
        }
        // An inset shorter than one space needs independent narrow ink.
        // Otherwise a clipped notehead can stand in for an entire shoulder.
        return span < gap && narrow < .6f * (span + 1);
    }

    /** A short trace can follow the rim of an open head at the end of a chord. */
    static boolean hollowRim(byte[] ink, int width, int left, int right, float[] centers, float gap, int side) {
        if (!(gap >= 6 && gap <= 10) || right - left > 1.65f * gap
                || left < 1 || right >= width - 1 || Math.abs(side) != 1) return false;
        float peak = centers[centers.length / 2];
        if (!Float.isFinite(peak)) return false;
        int mid = left + (right - left) / 2;
        int reach = Math.round(gap * .85f);
        int y = Math.round(peak - side * .42f * gap);
        if (y < reach || y + reach >= ink.length / width || mid < reach || mid + reach >= width) return false;
        int facing = 0, near = Math.round(gap * .58f);
        for (int x = mid - 2; x <= mid + 2; x++) {
            for (int d = near; d <= gap * 1.1f; d++) {
                int row = Math.round(peak) - d * side;
                if ((ink[row * width + x] & 255) <= 105
                        && (ink[(row + side) * width + x] & 255) <= 170) {
                    facing++;
                    break;
                }
            }
        }
        return facing >= 3 && WholeHeadPocketEvidence.hasEnclosedOpening(ink, width, ink.length / width,
                mid - reach, y - reach, mid + reach, y + reach, mid, y, gap);
    }

    static boolean outwardStems(
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            float[] centers,
            int side,
            float gap,
            int limit) {
        if (jumpsToRule(centers, right - left, gap)) return true;
        int lastX = -1, branches = 0;
        int radius = Math.max(1, Math.round(gap * .15f));
        float requiredBranch = gap * .75f;
        float requiredRule = gap * 3.5f;
        float ruleReach = gap * 5;
        for (int sample = centers.length / 5; sample < centers.length * 4 / 5; sample++) {
            if (!Float.isFinite(centers[sample])) continue;
            int x = Math.round(left + (sample + .5f) * (right - left) / centers.length);
            if (x == lastX || x < 0 || x >= width) continue;
            lastX = x;
            int start = Math.round(centers[sample]), ink = 0, blanks = 0;
            int first = Math.max(0, x - radius), last = Math.min(width - 1, x + radius);
            boolean rule = false;
            for (int xx = first; xx <= last; xx++)
                if (hasVerticalRule(gray, width, height, xx, start, ruleReach, requiredRule, limit)) {
                    rule = true;
                    break;
                }
            if (rule) continue;
            for (int distance = 1; distance <= gap; distance++) {
                int y = start + side * distance;
                if (y < 0 || y >= height) break;
                boolean present = false;
                int row = y * width;
                for (int at = row + first, end = row + last; at <= end; at++)
                    if ((gray[at] & 255) <= limit) {
                        present = true;
                        break;
                    }
                if (present) {
                    if (++ink >= requiredBranch) break;
                    blanks = 0;
                } else if (++blanks > 1) break;
            }
            if (ink >= requiredBranch && ++branches >= 3) return true;
        }
        return false;
    }

    private static boolean hasVerticalRule(
            byte[] gray, int width, int height, int x, int start, float reach, float minimum, int limit) {
        int span = 0;
        for (int side = -1; side <= 1; side += 2) {
            int blanks = 0;
            for (int distance = 0; distance <= reach; distance++) {
                int y = start + side * distance;
                if (y < 0 || y >= height) break;
                if ((gray[y * width + x] & 255) <= limit) {
                    if (++span >= minimum) return true;
                    blanks = 0;
                } else if (++blanks > 1) break;
            }
        }
        return span >= minimum;
    }
}
