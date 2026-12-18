// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Sample the oriented sheet once. Use a wider triangle filter on reductions so fine rules survive. */
final class ScoreLayoutRaster {
    private ScoreLayoutRaster() {}

    static CameraPerspective.Rasters crop(ScoreImageLayout.Region r, byte[] gray, int width, int height,
            int targetWidth) {
        int l = (int) Math.round(r.left() * width), t = (int) Math.round(r.top() * height);
        int w = (int) Math.round(r.right() * width) - l, h = (int) Math.round(r.bottom() * height) - t;
        if (l < 0 || t < 0 || w < 1 || h < 1 || l + w > width || t + h > height
                || (long) width * height != gray.length || targetWidth < 1 || targetWidth > 4096) return null;
        int origin = t * width + l, dx = 1, dy = width;
        switch (r.turns()) {
            case 0 -> {}
            case 1 -> { origin += w - 1; dx = width; dy = -1; }
            case 2 -> { origin += (h - 1) * width + w - 1; dx = -1; dy = -width; }
            case 3 -> { origin += (h - 1) * width; dx = -width; dy = 1; }
            default -> { return null; }
        }
        int sw = r.turns() % 2 == 0 ? w : h, sh = r.turns() % 2 == 0 ? h : w;
        int th = (int) Math.round((double) targetWidth * sh / sw);
        if (th < 1 || (long) th * targetWidth > 20_000_000) return null;
        if (r.plane() != null) return samplePlane(r, gray, width, height, targetWidth, th);
        byte[] out = new byte[targetWidth * th];
        var x = new Filter(sw, targetWidth);
        var y = new Filter(sh, th);
        // Only retain the few source rows touched by a single vertical sample.
        byte[][] rows = new byte[y.stride][targetWidth];
        int next = 0;
        for (int j = 0; j < th; j++) {
            int end = y.start[j] + y.count[j];
            for (; next < end; next++) {
                byte[] row = rows[next % rows.length];
                int offset = origin + next * dy;
                for (int i = 0; i < targetWidth; i++) {
                    int v = HALF, at = offset + x.start[i] * dx;
                    for (int k = 0; k < x.count[i]; k++, at += dx)
                        v += (gray[at] & 255) * x.weight[i * x.stride + k];
                    row[i] = (byte) (v >> SHIFT);
                }
            }
            for (int i = 0; i < targetWidth; i++) {
                int v = HALF;
                for (int k = 0; k < y.count[j]; k++)
                    v += (rows[(y.start[j] + k) % rows.length][i] & 255) * y.weight[j * y.stride + k];
                out[j * targetWidth + i] = (byte) (v >> SHIFT);
            }
        }
        return new CameraPerspective.Rasters(null, out, out, targetWidth, th);
    }

    private static CameraPerspective.Rasters samplePlane(ScoreImageLayout.Region r, byte[] pixels,
            int width, int height, int tw, int th) {
        byte[] out = new byte[tw * th];
        for (int j = 0; j < th; j++) {
            double y = r.top() + (j + .5) * (r.bottom() - r.top()) / th;
            for (int i = 0; i < tw; i++) {
                double x = r.left() + (i + .5) * (r.right() - r.left()) / tw;
                double sy = r.sourceY(x, y);
                double sx = r.sourceX(x, sy);
                out[j * tw + i] = CameraPerspective.interpolate(pixels, width, height,
                        sx * width - .5, sy * height - .5);
            }
        }
        return new CameraPerspective.Rasters(null, out, out, tw, th);
    }

    private static final int SHIFT = 22, HALF = 1 << (SHIFT - 1);

    private static final class Filter {
        final int[] start, count, weight;
        final int stride;
        Filter(int from, int to) {
            double scale = (double) from / to, radius = Math.max(1, scale);
            stride = 2 * (int) Math.ceil(radius) + 1;
            start = new int[to];
            count = new int[to];
            weight = new int[stride * to];
            for (int i = 0; i < to; i++) {
                double center = (i + .5) * scale;
                int first = Math.max(0, (int) (center - radius + .5));
                int end = Math.min(from, (int) (center + radius + .5));
                start[i] = first;
                count[i] = end - first;
                double total = 0;
                for (int k = first; k < end; k++) total += Math.max(0, 1 - Math.abs(k + .5 - center) / radius);
                for (int k = first; k < end; k++) {
                    double f = Math.max(0, 1 - Math.abs(k + .5 - center) / radius);
                    weight[i * stride + k - first] = (int) Math.round(f / total * (1 << SHIFT));
                }
            }
        }
    }
}
