// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;

/** Finds a distant sheet without assuming the camera was centered on it. */
final class DistantSheet {
    private DistantSheet() {}

    private static final int GRID = 128;

    interface Segmenter {
        byte[] predict(byte[] gray, int width, int height) throws Exception;
    }

    interface Reader {
        ScorePageInterpretation decode(CameraPerspective.Rasters page) throws Exception;
    }

    // Reusing the small source mask loses heads no subsequent enlargement can recover.
    // The adapters supply only the existing model and page decoder for their platform.
    static ScorePageInterpretation read(CameraPerspective camera, byte[] gray, int width, int height,
            Segmenter segmenter, Reader reader) throws Exception {
        if (!TablatureDecoder.detect(gray, width, height).isEmpty()) return null;
        try {
            var page = camera.rectify(null, gray, gray, width, height);
            if (page == null || !TablatureDecoder.detect(page.gray(), page.width(), page.height()).isEmpty())
                return null;
            byte[] labels = segmenter.predict(page.gray(), page.width(), page.height());
            var score = reader.decode(new CameraPerspective.Rasters(
                    labels, page.gray(), page.gray(), page.width(), page.height()));
            return score != null && score.notes().size() >= CameraPaperBoundary.MIN_RECTIFIED_NOTES
                    && score.measures().size() >= CameraPaperBoundary.MIN_RECTIFIED_MEASURES ? score : null;
        } catch (IllegalArgumentException | java.io.IOException unusableCrop) {
            return null;
        }
    }

    static CameraPerspective detect(byte[] gray, int width, int height) {
        // Estimate the surround independently of the paper. Do not assume black borders.
        int[] rim = new int[4 * GRID];
        for (int i = 0; i < GRID; i++) {
            int x = sample(i, width), y = sample(i, height);
            rim[4 * i] = gray[x] & 255;
            rim[4 * i + 1] = gray[(height - 1) * width + x] & 255;
            rim[4 * i + 2] = gray[y * width] & 255;
            rim[4 * i + 3] = gray[y * width + width - 1] & 255;
        }
        Arrays.sort(rim);
        int background = rim[3 * GRID];
        boolean white = background >= 248;
        int[] cols = new int[GRID], rows = new int[GRID];
        int threshold = 205;
        if (!white) {
            int[] histogram = new int[256];
            for (int y = 0; y < GRID; y++) {
                int row = sample(y, height) * width;
                for (int x = 0; x < GRID; x++) histogram[gray[row + sample(x, width)] & 255]++;
            }
            int bright = 255, count = 0;
            while (bright > 0 && (count += histogram[bright]) < GRID * GRID / 12) bright--;
            if (bright < 155 || bright - background < 12) return null;
            threshold = (background + bright) / 2;
        }
        for (int y = 0; y < GRID; y++) {
            int row = sample(y, height) * width;
            for (int x = 0; x < GRID; x++) {
                int tone = gray[row + sample(x, width)] & 255;
                if (white ? tone < threshold : tone > threshold) {
                    cols[x]++;
                    rows[y]++;
                }
            }
        }
        int min = white ? 1 : GRID / 8;
        int l = edge(cols, min, 1), r = edge(cols, min, -1);
        int t = edge(rows, min, 1), b = edge(rows, min, -1);
        if (r - l < 32 || r - l > (white ? 82 : 100) || b - t < 30) return null;
        int x0 = sample(l, width), x1 = sample(r, width);
        int y0 = sample(t, height), y1 = sample(b, height);
        CameraPerspective.Point tl, tr, br, bl;
        if (white) {
            // No visible paper edge. Check for faint ink, titles and dynamics
            // before adding padding. A mark outside the preview can veto the crop.
            for (int y = 0; y < height; y++) {
                int row = y * width;
                for (int x = 0; x < width; x++) {
                    if ((gray[row + x] & 255) >= 235) continue;
                    x0 = Math.min(x0, x);
                    x1 = Math.max(x1, x + 1);
                    y0 = Math.min(y0, y);
                    y1 = Math.max(y1, y + 1);
                }
            }
            int pad = (x1 - x0) / 12;
            x0 = Math.max(0, x0 - pad);
            x1 = Math.min(width, x1 + pad);
            y0 = Math.max(0, y0 - pad);
            y1 = Math.min(height, y1 + pad);
            if (x1 - x0 > .75 * width) return null;
            tl = point(x0, y0, width, height);
            tr = point(x1, y0, width, height);
            br = point(x1, y1, width, height);
            bl = point(x0, y1, width, height);
        } else {
            Line top = fit(gray, width, height, x0, x1, true, 1, threshold);
            Line bottom = fit(gray, width, height, x0, x1, true, -1, threshold);
            Line left = fit(gray, width, height, y0, y1, false, 1, threshold);
            Line right = fit(gray, width, height, y0, y1, false, -1, threshold);
            if (top == null || bottom == null || left == null || right == null) return null;
            tl = top.cross(left, width, height);
            tr = top.cross(right, width, height);
            br = bottom.cross(right, width, height);
            bl = bottom.cross(left, width, height);
        }
        double span = (tr.x() - tl.x() + br.x() - bl.x()) * .5;
        double ratio = (bl.y() - tl.y() + br.y() - tr.y()) * .5 * height / (span * width);
        if (!(span >= .28 && span <= .79 && ratio >= .72 && ratio <= 1.72)) return null;
        var candidate = CameraPerspective.distantSheet(tl, tr, br, bl, (int) Math.round(width * ratio));
        return candidate != null && printedStaffs(candidate, gray, width, height, ratio) ? candidate : null;
    }

    private static int sample(int i, int size) {
        return (int) ((2L * i + 1) * size / (2 * GRID));
    }

    private static int edge(int[] counts, int min, int step) {
        int i = step > 0 ? 0 : GRID - 1;
        while (i >= 0 && i < GRID && counts[i] < min) i += step;
        return i;
    }

    private static CameraPerspective.Point point(double x, double y, int width, int height) {
        return new CameraPerspective.Point(x / width, y / height);
    }

    private record Line(double slope, double intercept) {
        CameraPerspective.Point cross(Line vertical, int width, int height) {
            double x = (vertical.intercept + vertical.slope * intercept) / (1 - slope * vertical.slope);
            return point(x, slope * x + intercept, width, height);
        }
    }

    // Trace each side through the middle 70% of its projected span. A local bright
    // patch or a second page must not substitute for a continuous paper boundary.
    private static Line fit(byte[] gray, int width, int height, int start, int end,
            boolean horizontal, int direction, int threshold) {
        int stride = horizontal ? width : 1, size = horizontal ? height : width;
        int[] hits = new int[21];
        double sum = 0, weighted = 0;
        double step = (end - start) * .035;
        for (int i = -10; i <= 10; i++) {
            int along = (int) ((start + end) * .5 + i * step);
            int base = horizontal ? along : along * width;
            int depth = direction > 0 ? 0 : size - 1;
            int run = 0;
            for (; depth >= 0 && depth < size; depth += direction) {
                if ((gray[base + depth * stride] & 255) <= threshold) run = 0;
                else if (++run == 6) break;
            }
            if (run != 6 || depth < 8 || depth >= size - 8) return null;
            int hit = depth - direction * 5 + (direction < 0 ? 1 : 0);
            hits[i + 10] = hit;
            sum += hit;
            weighted += i * hit;
        }
        double mean = sum / 21, delta = weighted / 770; // sum of i squared, -10..10
        if (Math.abs(delta) > .28 * step) return null;
        for (int i = -10; i <= 10; i++)
            if (Math.abs(hits[i + 10] - mean - delta * i) > Math.max(2, size * .003)) return null;
        return new Line(delta / step, mean - delta / step * (start + end) * .5);
    }

    private static boolean printedStaffs(CameraPerspective camera, byte[] gray, int width, int height, double ratio) {
        int w = 1024, h = (int) Math.round(w * ratio);
        int[] strength = new int[h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x += 8) {
                var p = camera.source((x + .5) / w, (y + .5) / h);
                int sx = (int) (p.x() * width), sy = (int) (p.y() * height);
                if (sx >= 0 && sx < width && sy >= 0 && sy < height
                        && (gray[sy * width + sx] & 255) < 195) strength[y]++;
            }
        }
        // Repeated text baselines can also produce five periodic peaks. The spaces
        // between real rules must be substantially lighter than the rules themselves.
        int first = -1;
        for (var staff : RawStaffLineDetector.detectFromStrength(strength, 36, h)) {
            int quiet = 0;
            for (int i = 1; i < 5; i++) {
                int a = staff.rows()[i - 1], b = staff.rows()[i];
                if (strength[(a + b) / 2] * 3 < Math.min(strength[a], strength[b])) quiet++;
            }
            if (quiet < 3) continue;
            if (first < 0) first = staff.top();
            else if (staff.bottom() - first > h / 4) return true;
        }
        return false;
    }
}
