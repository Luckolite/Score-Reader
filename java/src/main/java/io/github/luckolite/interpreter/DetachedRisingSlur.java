// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/**
 * An unjoined upward arc to the right of a bare upward shaft does not own a beam.
 * A real hook must share the shaft root; an ascending beam must still meet it.
 */
final class DetachedRisingSlur {
    static boolean provesInShadow(byte[] gray, int width, int height, int x, int tip, float gap) {
        int from = tip - Math.round(gap * .81f), to = tip + Math.round(gap * 1.31f);
        int left = x - Math.round(gap * 2.3f), right = x - Math.round(gap * 1.36f);
        if (gray == null || gap < 8 || gap > 35 || left < 0 || right >= width || from < 0 || to >= height)
            return false;
        int[] tones = new int[32];
        int count = 0;
        for (int y = from; y <= to; y += 2)
            for (int col = left; col < right; col += 2) {
                tones[(gray[y * width + col] & 255) >>> 3]++;
                count++;
            }
        int target = Math.round(count * .85f), accumulated = 0, bucket = 0;
        while (bucket < tones.length - 1 && (accumulated += tones[bucket]) < target) bucket++;
        int paper = bucket * 8 + 4;
        return paper >= 76 && paper <= 156
                && proves(gray, width, height, x, tip, gap, paper - 24, paper - 21, true);
    }

    static boolean proves(byte[] gray, int width, int height, int x, int tip, float gap) {
        return proves(gray, width, height, x, tip, gap, 157, 180, false);
    }

    private static boolean proves(byte[] gray, int width, int height, int x, int tip, float gap,
            int darkness, int staffDarkness, boolean continuous) {
        if (gray == null) return false;
        int from = tip - Math.round(gap * .81f);
        int to = tip + Math.round(gap * 1.31f);
        int flank = Math.round(gap * 2.3f);
        if (gap < 8 || from < 0 || to >= height || x - flank < 0 || x + flank >= width)
            return false;
        int rootSide = Math.round(gap * .24f);
        int rootTop = tip - Math.round(gap * .25f);
        int rootBottom = tip + Math.round(gap * .31f);
        int rootRows = 0;
        int[] counts = new int[3], sums = new int[3];
        int[] runs = continuous ? new int[3] : null;
        int[] offsets = {
            Math.round(gap * .55f), Math.round(gap * .77f), Math.round(gap * 1.05f)
        };
        for (int y = from; y <= to; y++) {
            int row = y * width;
            boolean staff = staffRule(gray, row, x, gap, flank, staffDarkness);
            if (!staff && y >= rootTop && y <= rootBottom
                    && (dark(gray, row + x - rootSide, darkness) || dark(gray, row + x + rootSide, darkness))
                    && ++rootRows >= 2) return false;
            for (int i = 0; i < offsets.length; i++) {
                boolean ink = !staff && dark(gray, row + x + offsets[i], darkness);
                if (runs == null) {
                    if (ink) {
                        counts[i]++;
                        sums[i] += y - tip;
                    }
                } else if (ink) {
                    if (++runs[i] > counts[i]) {
                        counts[i] = runs[i];
                        sums[i] = runs[i] * (2 * (y - tip) - runs[i] + 1) / 2;
                    }
                } else runs[i] = 0;
            }
        }
        for (int count : counts) if (count < Math.max(2, Math.round(gap * .16f))) return false;
        float near = sums[0] / (float) counts[0];
        float middle = sums[1] / (float) counts[1];
        float far = sums[2] / (float) counts[2];
        return near - middle >= gap * .10f && middle - far >= gap * .10f
                && near - far >= gap * .38f;
    }

    private static boolean staffRule(byte[] gray, int row, int x, float gap, int flank, int darkness) {
        int start = Math.round(gap * 1.36f);
        int left = 0, right = 0;
        for (int d = start; d < flank; d++) {
            if (dark(gray, row + x - d, darkness)) left++;
            if (dark(gray, row + x + d, darkness)) right++;
        }
        return Math.min(left, right) >= (flank - start) * .8f;
    }

    private static boolean dark(byte[] gray, int i, int darkness) {
        return (gray[i] & 255) < darkness;
    }

    // The prepared raster already proved a continuous arc. On shaded paper,
    // follow its dark core independently before treating a one-raster hook as
    // an alias. A real flag must have room to leave the arc beside the shaft.
    static boolean shadedCrossing(byte[] gray, byte[] raw, int width, int height,
            int x, int tip, float gap, int count) {
        if (raw == null || gray == raw || raw.length != gray.length) return false;
        int threshold = BeamInkThreshold.at(raw, width, height, x, tip, tip, gap);
        if (threshold >= 165) return false;
        int core = (threshold + 32) * 5 / 8;
        return bowedAcrossTip(raw, width, height, x, tip, gap, count, core)
                && singleStroke(gray, width, x, tip, gap, 160)
                && singleStroke(raw, width, x, tip, gap, core);
    }

    private static boolean singleStroke(byte[] ink, int width, int x, int tip, float gap, int cut) {
        int radius = Math.round(gap);
        for (int d = Math.round(.36f * gap); d <= Math.round(.75f * gap); d++) {
            int start = -1, end = -1;
            for (int y = tip - radius; y <= tip + radius; y++) {
                if (!dark(ink, y * width + x + d, cut)) continue;
                if (start < 0) start = y;
                else if (end + 1 != y) return false;
                end = y;
            }
            if (start < 0 || end - start + 1 > .5f * gap) return false;
        }
        return true;
    }

    // A broad phrase arc can graze a bare stem or pass over its true beam.
    // Follow the two arms together: the sum of the heights cancels local tilt.
    // Stop as soon as the bend is clear, before another symbol cuts the curve.
    static boolean bowedAcrossTip(byte[] gray, int width, int height, int x, int tip,
            float gap, int count) {
        return bowedAcrossTip(gray, width, height, x, tip, gap, count, 160);
    }

    static boolean bowedAcrossTip(byte[] gray, int width, int height, int x, int tip,
            float gap, int count, int cut) {
        if (gray == null || gray.length != (long) width * height || !(gap >= 12 && gap <= 32)
                || count < 1 || count > 2 || x < 3 * gap || x + 3 * gap >= width
                || tip < 3 * gap || tip + 3 * gap >= height)
            return false;
        int start = Math.round(gap * .36f), middle = Math.round(gap * 1.9f);
        int left = count == 2 ? tip - Math.round(.4f * gap) : tip, right = left;
        int first = 0, mid = 0, total = 0, primary = 0;
        int firstLeft = 0, leftInk = 0;
        int end = Math.min(Math.round(gap * 6.5f), Math.min(x, width - 1 - x));
        for (int d = start; d <= end; d++) {
            for (int side = -1; side <= 1; side += 2) {
                int col = x + d * side;
                int center = side < 0 ? left : right;
                int search = d == start ? Math.round(.65f * gap) : 1;
                int row = center;
                for (int i = 0; i <= search; i++) {
                    if ((gray[(center - i) * width + col] & 255) < cut) { row = center - i; break; }
                    if ((gray[(center + i) * width + col] & 255) < cut) { row = center + i; break; }
                }
                if ((gray[row * width + col] & 255) >= cut) return false;
                int lo = row, hi = row;
                while (row - lo <= gap && lo > 0 && (gray[(lo - 1) * width + col] & 255) < cut) lo--;
                while (hi - row <= gap && hi + 1 < height && (gray[(hi + 1) * width + col] & 255) < cut) hi++;
                int thickness = hi - lo + 1;
                if (thickness < .12f * gap || thickness > .57f * gap) return false;
                int next = (lo + hi) / 2;
                if (Math.abs(next - tip) > 2 * gap || d != start && Math.abs(next - center) > 2) return false;
                total += thickness;
                if (side < 0) {
                    left = next;
                    leftInk += thickness;
                } else right = next;
                if (d == start || d == Math.round(gap * .65f)) {
                    // Subtracting a second rail requires one visible primary beam.
                    int dark = 0;
                    for (int y = tip - Math.round(gap); y <= tip + Math.round(gap); y++)
                        if ((y < lo || y > hi) && (gray[y * width + col] & 255) < cut) dark++;
                    if (dark > .49f * gap) {
                        if (d == start) primary = primary == 0 ? side : 2;
                        else if (primary != side) return false;
                    }
                    else if (dark > .16f * gap || d != start && primary == side) return false;
                }
            }
            if (d == start) {
                if (Math.abs(left - right) > gap * .25f || Math.abs(primary) != count - 1) return false;
                firstLeft = left;
                first = left + right;
            }
            if (d == middle) mid = left + right;
            if (d < 3 * gap || total > 2 * (d - start + 1) * gap * .45f) continue;
            int bend = left + right - first;
            float fraction = (middle - start) / (float) (d - start);
            if (Math.abs(bend) >= .30f * gap && Math.abs(bend) <= 1.6f * gap
                    && Math.abs(mid - first - fraction * fraction * bend) <= .13f * gap) {
                // One arm may be a staff rule continued by a much thicker,
                // sloping beam. Their combined center moves like a bow.
                if (count == 1 && (left == firstLeft && 4 * leftInk <= total
                        || right == first - firstLeft && 4 * (total - leftInk) <= total)) continue;
                return true;
            }
        }
        return false;
    }
}
