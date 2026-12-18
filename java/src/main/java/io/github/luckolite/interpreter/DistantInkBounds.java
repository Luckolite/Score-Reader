// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Recover the ink envelope when the paper and surround have no reliable contrast. */
final class DistantInkBounds {
    private DistantInkBounds() {}

    static CameraPerspective detect(byte[] gray, int width, int height, int background, int dx, int dy) {
        int[] column = new int[width], rowLight = new int[height];
        for (int x = 0; x < width; x++) column[x] = background + DistantPaperOutline.offset(dx, x, width);
        for (int y = 0; y < height; y++) rowLight[y] = DistantPaperOutline.offset(dy, y, height);
        // Slant is observable even when the physical paper corners are invisible.
        // Sample complete columns so faint, one-pixel staff lines remain represented.
        int count = 0;
        int[] xs = new int[128], ends = new int[128], ys = new int[32768];
        for (int i = 0; i < xs.length; i++) {
            int x = xs[i] = (int) ((i + .5) * width / xs.length);
            for (int y = 0; y < height; y++) {
                if ((gray[y * width + x] & 255) >= column[x] + rowLight[y] - 26) continue;
                if (count == ys.length) return null;
                ys[count++] = y;
            }
            ends[i] = count;
        }
        if (count < 128) return null;
        double slope = slope(xs, ys, ends, height, width / 2f);
        double cos = 1 / Math.hypot(slope, 1), sin = slope * cos;
        double left = Double.POSITIVE_INFINITY, right = -left, top = left, bottom = -left;
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                int at = row + x;
                int tone = gray[at] & 255;
                int light = column[x] + rowLight[y];
                if (tone >= light - 20) continue;
                // Disregard only isolated weak specks. Keep faint connected
                // pencil strokes and every dark mark, even far outside the staff.
                if (tone >= light - 35 && x > 0 && x < width - 1 && y > 0 && y < height - 1
                        && (gray[at - 1] & 255) >= light - 20 && (gray[at + 1] & 255) >= light - 20
                        && (gray[at - width] & 255) >= light - 20
                        && (gray[at + width] & 255) >= light - 20) continue;
                double u = cos * (x + .5) + sin * (y + .5), v = cos * (y + .5) - sin * (x + .5);
                left = Math.min(left, u);
                right = Math.max(right, u);
                top = Math.min(top, v);
                bottom = Math.max(bottom, v);
            }
        }
        if (!(right - left > .115 * width && right - left < .66 * width)) return null;
        double margin = Math.floor((right - left + 1) / 12) + .5;
        for (double pad : new double[] {margin, margin / 2, 2}) {
            double l = left - pad, r = right + pad, t = top - pad, b = bottom + pad;
            var tl = point(l, t, cos, sin, width, height);
            var tr = point(r, t, cos, sin, width, height);
            var br = point(r, b, cos, sin, width, height);
            var bl = point(l, b, cos, sin, width, height);
            if (Math.min(tl.x(), bl.x()) < 0 || Math.max(tr.x(), br.x()) > 1
                    || Math.min(tl.y(), tr.y()) < 0 || Math.max(bl.y(), br.y()) > 1) continue;
            return DistantSheet.checked(tl, tr, br, bl, gray, width, height);
        }
        return null;
    }

    private static CameraPerspective.Point point(double u, double v, double cos, double sin, int width, int height) {
        return new CameraPerspective.Point((cos * u - sin * v) / width, (sin * u + cos * v) / height);
    }

    private static float slope(int[] xs, int[] ys, int[] ends, int height, float center) {
        int[] projection = new int[height];
        long best = 0;
        float slope = 0;
        for (int pass = 0; pass < 2; pass++) {
            float coarse = slope;
            int limit = pass == 0 ? 45 : 6;
            for (int i = -limit; i <= limit; i++) {
                float test = coarse + i * (pass == 0 ? .006f : .0005f);
                long score = StaffLabelProjection.staffProjectionScore(xs, ys, height, center, test, projection, ends);
                if (score > best || (score == best && Math.abs(test) < Math.abs(slope))) {
                    best = score;
                    slope = test;
                }
            }
        }
        return Math.abs(slope) < .001f ? 0 : slope;
    }
}
