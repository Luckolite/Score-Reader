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
        return detect(gray, width, height, null);
    }

    static CameraPerspective detect(byte[] gray, int width, int height, DistantSheet.Probe probe) {
        int[] histogram = new int[256], rim = new int[256];
        byte[] grid = new byte[AREA];
        int inkLeft = SIDE, inkRight = -1;
        for (int y = 0; y < SIDE; y++) {
            int row = sample(y, height) * width;
            for (int x = 0; x < SIDE; x++) {
                byte value = gray[row + sample(x, width)];
                grid[y * SIDE + x] = value;
                int tone = value & 255;
                if (x == 0 || y == 0 || x == SIDE - 1 || y == SIDE - 1) rim[tone]++;
            }
        }
        int outside = percentile(rim, 2 * SIDE);
        // Estimate only a smooth illumination gradient supported on all four borders.
        // Never change the raster used to fit the edges, verify the staffs or decode.
        int dx = 0, dy = 0;
        if (outside >= 160 && percentile(rim, 7 * SIDE / 2) - percentile(rim, SIDE / 2) >= 6) {
            int horizontal = rimDifference(grid, SIDE, 1);
            int vertical = rimDifference(grid, 1, SIDE);
            if (smoothRim(grid, outside, horizontal, vertical)) {
                dx = horizontal;
                dy = vertical;
            }
        }
        int grayPaper = 0;
        for (int y = 0; y < SIDE; y++) {
            int rowOffset = offset(dy, y, SIDE);
            for (int x = 0; x < SIDE; x++) {
                int index = y * SIDE + x;
                int tone = (grid[index] & 255) - offset(dx, x, SIDE) - rowOffset;
                tone = Math.max(0, Math.min(255, tone));
                grid[index] = (byte) tone;
                histogram[tone]++;
                if (tone >= 100 && tone <= outside - 8) grayPaper++;
                if (tone < outside - 35) {
                    inkLeft = Math.min(x, inkLeft);
                    inkRight = Math.max(x, inkRight);
                }
            }
        }
        int paper = percentile(histogram, AREA - MIN_AREA / 2);
        boolean bright = paper >= 150 && paper - outside >= 8;
        boolean dark = outside >= 150 && grayPaper >= MIN_AREA / 2;
        if ((bright || dark) && competingSurfaces(grid, width, height, outside)) return null;
        if (bright) {
            // A cast shadow may cover an entire edge. A second, lower threshold
            // is safe only if the same four physical transitions can be fitted.
            int split = (paper + outside) / 2;
            var result = component(grid, gray, width, height, split, false, probe);
            if (result != null) return result;
            if (paper - outside >= 50)
                return component(grid, gray, width, height, outside + (paper - outside) / 4, false, probe);
            // A visible but incomplete or ambiguous sheet must not be reinterpreted as blank margins.
            return null;
        }
        if (dark) {
            // A darker sheet still has a light writing surface. Require a connected
            // region plus four inward drops in brightness, not just black printing.
            for (int i = 0; i < AREA; i++) grid[i] = (byte) ~grid[i];
            var result = component(grid, gray, width, height, 255 - outside + 5, true, probe);
            if (result != null) return result;
        }
        if (outside < 160 || inkRight - inkLeft > SIDE * .78)
            return null;
        return DistantInkBounds.detect(gray, width, height, outside, dx, dy);
    }

    private static int rimDifference(byte[] grid, int step, int across) {
        int[] differences = new int[SIDE];
        for (int i = 0; i < SIDE; i++)
            differences[i] = (grid[i * step + (SIDE - 1) * across] & 255) - (grid[i * step] & 255);
        java.util.Arrays.sort(differences);
        return differences[SIDE / 2];
    }

    static int offset(int change, int index, int length) {
        return change * (2 * index + 1 - length) / (2 * length);
    }

    private static boolean smoothRim(byte[] grid, int outside, int dx, int dy) {
        int misses = 0;
        for (int i = 0; i < SIDE; i++) {
            for (int edge = 0; edge < 4; edge++) {
                int x = edge < 2 ? i : (edge - 2) * (SIDE - 1);
                int y = edge < 2 ? edge * (SIDE - 1) : i;
                int expected = outside + offset(dx, x, SIDE) + offset(dy, y, SIDE);
                if (Math.abs((grid[y * SIDE + x] & 255) - expected) > 5) misses++;
            }
        }
        return misses <= SIDE / 3;
    }

    private static int sample(int i, int length) {
        return (int) ((2L * i + 1) * length / (2 * SIDE));
    }

    private static int percentile(int[] histogram, int count) {
        for (int i = 0; i < histogram.length; i++)
            if ((count -= histogram[i]) <= 0) return i;
        return 255;
    }

    private static CameraPerspective component(byte[] grid, byte[] gray, int width, int height, int split, boolean darker, DistantSheet.Probe probe) {
        int[] queue = new int[AREA];
        byte[] seen = new byte[AREA];
        int[] corners = new int[4];
        int largest = 0, second = 0;
        for (int start = 0; start < AREA; start++) {
            if (seen[start] != 0 || (grid[start] & 255) <= split) continue;
            int count = flood(start, grid, split, seen, queue);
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
                    points[i], points[(i + 1) % 4], i % 2 == 0, darker);
            if (lines[i] == null) return null;
        }
        for (int i = 0; i < 4; i++) {
            var p = CameraPaperBoundary.intersect(lines[(i + 3) % 4], lines[i], width, height);
            if (p == null || Math.abs(p.x() - points[i].x()) > .085
                    || Math.abs(p.y() - points[i].y()) > .085) return null;
            // A rule deep inside a sheet cannot replace an unseen frame edge.
            // Where the surface reaches the first grid cell, only accept a
            // transition close to that cell at the original resolution.
            if (displacedFrameEdge(points[i].x(), p.x()) || displacedFrameEdge(points[i].y(), p.y())) return null;
            points[i] = p;
        }
        return DistantSheet.checked(points[0], points[1], points[2], points[3], gray, width, height, probe);
    }

    private static boolean displacedFrameEdge(double estimate, double fitted) {
        return (estimate * SIDE < 1 || (1 - estimate) * SIDE < 1)
                && Math.abs(fitted - estimate) * SIDE > 1.5;
    }

    // On uneven surfaces a bright highlight can extend one of the diagonal
    // extremes. Recover a side only when independent contrast steps agree.
    private static CameraPaperBoundary.PixelLine recoverSide(byte[] gray, int width, int height,
            CameraPerspective.Point a, CameraPerspective.Point b, boolean horizontal, boolean darker) {
        int stride = horizontal ? width : 1;
        int length = horizontal ? height : width;
        double x0 = horizontal ? a.x() * width : a.y() * height;
        double x1 = horizontal ? b.x() * width : b.y() * height;
        double y0 = horizontal ? a.y() * height : a.x() * width;
        double y1 = horizontal ? b.y() * height : b.x() * width;
        int direction = ((x1 > x0) == horizontal) ? 1 : -1;
        int sign = darker ? -1 : 1;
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
                // A printed rule has paper on its far side. Probe beyond the
                // rule as well as close to the crossing, even on a partial sheet.
                int far = Math.min(room, Math.max(24, length / 50));
                int inner = gray[at + delta] & 255;
                int jump = sign * (inner - (gray[at - delta] & 255));
                if (jump < 4 || inner < 100) continue;
                int outside = gray[at - delta * far] & 255;
                for (int d = 3; d < far; d += 2) {
                    int tone = gray[at - delta * d] & 255;
                    outside = darker ? Math.min(outside, tone) : Math.max(outside, tone);
                }
                int inside = Math.max(inner, Math.max(gray[at + delta * 2] & 255, gray[at + delta * 12] & 255));
                if (sign * (inside - outside) < 7) continue;
                // Black notation can produce a larger jump than light paper on a pale desk.
                // Prefer a transition within two grid cells of the connected surface.
                int strength = sign * (inside - outside) + jump + 2 * inside;
                if (Math.abs(j - near) * SIDE <= 2 * length) strength += 1024;
                if (strength > best) {
                    best = strength;
                    boolean dark = (gray[at] & 255) < (inside + outside) / 2;
                    crossing = j + (dark == (sign * direction > 0) ? 1 : 0);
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

    // A smaller or shadowed second page can disappear at the primary threshold.
    // Compare both polarities against the surround before selecting a sheet.
    private static boolean competingSurfaces(byte[] grid, int width, int height, int outside) {
        byte[] contrast = new byte[AREA], seen = new byte[AREA];
        for (int i = 0; i < AREA; i++) contrast[i] = (byte) Math.abs((grid[i] & 255) - outside);
        int[] queue = new int[AREA];
        int surfaces = 0;
        for (int start = 0; start < AREA; start++) {
            if (seen[start] != 0 || (contrast[start] & 255) < 7) continue;
            int count = flood(start, contrast, 6, seen, queue);
            if (count >= MIN_AREA && sheetShaped(queue, count, width, height) && ++surfaces > 1)
                return true;
        }
        return false;
    }

    private static int flood(int start, byte[] grid, int split, byte[] seen, int[] queue) {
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
        return count;
    }

    private static boolean sheetShaped(int[] pixels, int count, int width, int height) {
        int left = SIDE, right = 0, bottom = 0;
        for (int i = 0; i < count; i++) {
            left = Math.min(left, pixels[i] % SIDE);
            right = Math.max(right, pixels[i] % SIDE);
            bottom = Math.max(bottom, pixels[i] / SIDE);
        }
        int columns = right - left + 1, rows = bottom - pixels[0] / SIDE + 1;
        double ratio = (double) rows * height / (columns * width);
        return ratio >= .5 && ratio <= 2 && count >= columns * rows * .45;
    }

    private static int add(int index, byte[] grid, int split, byte[] seen, int[] queue, int count) {
        if (seen[index] == 0 && (grid[index] & 255) > split) {
            seen[index] = 1;
            queue[count++] = index;
        }
        return count;
    }
}
