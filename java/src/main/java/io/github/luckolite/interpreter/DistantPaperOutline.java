// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Propose one connected paper surface, then prove its four edges at source resolution. */
final class DistantPaperOutline {
    private DistantPaperOutline() {}

    private static final int SIDE = 192;
    private static final int AREA = SIDE * SIDE;
    // A narrow sheet in a tall photograph can occupy less than 5% of the frame.
    private static final int MIN_AREA = AREA / 64;

    static CameraPerspective detect(byte[] gray, int width, int height) {
        int[] histogram = new int[256], rim = new int[256];
        byte[] grid = new byte[AREA];
        int inkLeft = SIDE, inkRight = -1;
        for (int y = 0; y < SIDE; y++) {
            int row = sample(y, height) * width;
            for (int x = 0; x < SIDE; x++) {
                byte value = gray[row + sample(x, width)];
                grid[y * SIDE + x] = value;
                int tone = value & 255;
                histogram[tone]++;
                if (x == 0 || y == 0 || x == SIDE - 1 || y == SIDE - 1) rim[tone]++;
                if (tone < 205) {
                    inkLeft = Math.min(x, inkLeft);
                    inkRight = Math.max(x, inkRight);
                }
            }
        }
        int outside = percentile(rim, 2 * SIDE);
        int paper = percentile(histogram, AREA - MIN_AREA / 2);
        if (paper >= 150 && paper - outside >= 8) {
            // A cast shadow may cover an entire edge. A second, lower threshold
            // is safe only if the same four physical transitions can be fitted.
            int split = (paper + outside) / 2;
            var result = component(grid, gray, width, height, split);
            if (result != null) return result;
            if (paper - outside >= 50)
                return component(grid, gray, width, height, outside + (paper - outside) / 4);
            // A visible but incomplete or ambiguous sheet must not be reinterpreted as blank margins.
            return null;
        }
        if (outside < 228 || inkRight - inkLeft > SIDE * .78)
            return null;
        return DistantInkBounds.detect(gray, width, height, outside);
    }

    private static int sample(int i, int length) {
        return (int) ((2L * i + 1) * length / (2 * SIDE));
    }

    private static int percentile(int[] histogram, int count) {
        for (int i = 0; i < histogram.length; i++)
            if ((count -= histogram[i]) <= 0) return i;
        return 255;
    }

    private static CameraPerspective component(byte[] grid, byte[] gray, int width, int height, int split) {
        int[] queue = new int[AREA];
        byte[] seen = new byte[AREA];
        int[] corners = new int[4];
        int largest = 0, second = 0;
        for (int start = 0; start < AREA; start++) {
            if (seen[start] != 0 || (grid[start] & 255) <= split) continue;
            int count = 1;
            queue[0] = start;
            seen[start] = 1;
            for (int k = 0; k < count; k++) {
                int at = queue[k], x = at % SIDE;
                if (x > 0) count = add(at - 1, grid, split, seen, queue, count);
                if (x < SIDE - 1) count = add(at + 1, grid, split, seen, queue, count);
                if (at >= SIDE) count = add(at - SIDE, grid, split, seen, queue, count);
                if (at < AREA - SIDE) count = add(at + SIDE, grid, split, seen, queue, count);
            }
            if (count <= largest) {
                second = Math.max(second, count);
                continue;
            }
            second = largest;
            largest = count;
            if (count < MIN_AREA) continue;
            // Extreme diagonal projections recover a mildly rolled quadrilateral.
            int low = 2 * SIDE, high = 0, min = SIDE, max = -SIDE;
            for (int k = 0; k < count; k++) {
                int at = queue[k], x = at % SIDE, y = at / SIDE;
                if (x + y < low) { low = x + y; corners[0] = at; }
                if (x - y > max) { max = x - y; corners[1] = at; }
                if (x + y > high) { high = x + y; corners[2] = at; }
                if (x - y < min) { min = x - y; corners[3] = at; }
            }
        }
        if (largest < MIN_AREA || second > largest / 3) return null;
        var points = new CameraPerspective.Point[4];
        for (int i = 0; i < 4; i++) {
            int x = corners[i] % SIDE, y = corners[i] / SIDE;
            // The first grid cell can still contain a real margin at source resolution.
            points[i] = new CameraPerspective.Point((x + .5) / SIDE, (y + .5) / SIDE);
        }
        double span = points[1].x() + points[2].x() - points[0].x() - points[3].x();
        if (span < .26 || span > 1.62) return null;
        var lines = new CameraPaperBoundary.PixelLine[4];
        for (int i = 0; i < 4; i++) {
            lines[i] = recoverSide(gray, width, height,
                    points[i], points[(i + 1) % 4], i % 2 == 0);
            if (lines[i] == null) return null;
        }
        for (int i = 0; i < 4; i++) {
            var p = CameraPaperBoundary.intersect(lines[(i + 3) % 4], lines[i], width, height);
            if (p == null || Math.abs(p.x() - points[i].x()) > .085
                    || Math.abs(p.y() - points[i].y()) > .085) return null;
            points[i] = p;
        }
        return DistantSheet.checked(points[0], points[1], points[2], points[3], gray, width, height);
    }

    // On uneven surfaces a bright highlight can extend one of the diagonal
    // extremes. Recover a side only when independent contrast steps agree.
    private static CameraPaperBoundary.PixelLine recoverSide(byte[] gray, int width, int height,
            CameraPerspective.Point a, CameraPerspective.Point b, boolean horizontal) {
        int stride = horizontal ? width : 1;
        int length = horizontal ? height : width;
        double x0 = horizontal ? a.x() * width : a.y() * height;
        double x1 = horizontal ? b.x() * width : b.y() * height;
        double y0 = horizontal ? a.y() * height : a.x() * width;
        double y1 = horizontal ? b.y() * height : b.x() * width;
        int direction = ((x1 > x0) == horizontal) ? 1 : -1;
        int[] ys = new int[25];
        int center = (int) ((x0 + x1) / 2);
        int step = (int) Math.round((x1 - x0) / 34);
        if (Math.abs(step) < 3) return null;
        for (int k = -12; k <= 12; k++) {
            int base = (center + k * step) * (horizontal ? 1 : width);
            int near = (int) ((y0 + y1) / 2 + k * (y1 - y0) / 34);
            int best = 0, crossing = -1;
            for (int j = Math.max(1, near - length / 14); j < Math.min(length - 1, near + length / 14); j++) {
                int at = base + j * stride, delta = direction * stride;
                int room = direction > 0 ? j : length - 1 - j;
                if (length - 1 - room < 12) continue;
                int outside = Math.max(gray[at - delta * Math.min(room, 4)] & 255,
                        gray[at - delta * Math.min(room, 12)] & 255);
                int inside = Math.min(gray[at + delta * 4] & 255, gray[at + delta * 12] & 255);
                if (inside < 135 || inside - outside < 7) continue;
                int jump = (gray[at + delta] & 255) - (gray[at - delta] & 255);
                // Black notation can produce a larger jump than light paper on a pale desk.
                // Prefer a transition within two grid cells of the connected surface.
                int strength = inside - outside + jump + 2 * inside;
                if (Math.abs(j - near) * SIDE <= 2 * length) strength += 1024;
                if (jump >= 4 && strength > best) {
                    best = strength;
                    boolean dark = (gray[at] & 255) < (inside + outside) / 2;
                    crossing = j + (dark == (direction > 0) ? 1 : 0);
                }
            }
            ys[k + 12] = crossing;
        }
        int support = 0;
        double intercept = 0, slope = 0;
        double tolerance = Math.max(2, length * .0025);
        for (int i = 0; i < 13; i++) {
            if (ys[i] < 0) continue;
            for (int j = i + 12; j < ys.length; j++) {
                if (ys[j] < 0) continue;
                double d = (ys[j] - ys[i]) / (double) (j - i);
                if (Math.abs(d) > .35 * Math.abs(step)) continue;
                int count = 0;
                for (int k = 0; k < ys.length; k++)
                    if (ys[k] >= 0 && Math.abs(ys[k] - ys[i] - (k - i) * d) <= tolerance) count++;
                if (count > support) {
                    support = count;
                    slope = d;
                    intercept = ys[i] + (12 - i) * d;
                }
            }
        }
        if (support < 13) return null;
        double sy = 0, sx = 0, sxx = 0, sxy = 0;
        for (int k = -12; k <= 12; k++) {
            int y = ys[k + 12];
            if (y < 0 || Math.abs(y - intercept - k * slope) > tolerance) continue;
            sy += y;
            sx += k;
            sxx += k * k;
            sxy += k * y;
        }
        slope = (support * sxy - sx * sy) / (support * sxx - sx * sx);
        intercept = (sy - slope * sx) / support;
        return horizontal ? new CameraPaperBoundary.PixelLine(center, intercept, step, slope)
                : new CameraPaperBoundary.PixelLine(intercept, center, slope, step);
    }

    private static int add(int index, byte[] grid, int split, byte[] seen, int[] queue, int count) {
        if (seen[index] == 0 && (grid[index] & 255) > split) {
            seen[index] = 1;
            queue[count++] = index;
        }
        return count;
    }
}
