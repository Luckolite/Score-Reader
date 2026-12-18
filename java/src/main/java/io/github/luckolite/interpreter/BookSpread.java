// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.ScoreImageLayout.Region;

import java.util.Arrays;
import java.util.List;

/**
 * A book photographed against a darker surround. Search for the crease, then verify both staves.
 */
final class BookSpread {
    private BookSpread() {}

    // Search for a sustained shadow between two bright pages on a coarse luminance grid.
    private static final int N = 120;

    record Plane(double fold, double pivot, double lean, double slope, double spacing) {
        Plane(double fold, double pivot, double lean, double slope) {
            this(fold, pivot, lean, slope, 0);
        }

        double x(double x, double y) {
            return x + lean * (y - pivot);
        }

        double y(double x, double y) {
            return y + slope * (x - fold);
        }

        double inverseX(double x, double y) {
            return x - lean * (y - pivot);
        }

        double inverseY(double x, double y) {
            return y - slope * (x - fold);
        }
    }

    // The two leaves share a stacked raster. Reduce only when the most widely
    // spaced staves would exceed 32 pixels and the other leaf still has 10 at half scale.
    static int analysisWidth(List<Region> pages, int requested) {
        double small = Double.POSITIVE_INFINITY, large = 0;
        for (var r : pages) {
            if (r.plane() == null) return requested;
            small = Math.min(small, r.plane().spacing());
            large = Math.max(large, r.plane().spacing());
        }
        return large * requested > 32 && small * 1024 >= 10 ? Math.min(requested, 1024) : requested;
    }

    private record Fold(int x, int y, int drift) {
        int at(int row) {
            return x + (int) Math.round((row - y) * drift / 40.);
        }
    }

    static List<ScoreImageLayout.Region> detect(byte[] g, int w, int h) {
        if (w < 700 || h < 600 || w > 1.9 * h || h > 1.9 * w) return List.of();
        int rows = (int) Math.round((double) h * N / w);
        int[][] v = new int[rows][N];
        for (int y = 0; y < rows; y++)
            for (int x = 0; x < N; x++) {
                int s = 0;
                for (int i = 1; i <= 5; i++)
                    for (int j = 1; j <= 5; j++)
                        s +=
                                g[((6 * y + i) * h / (6 * rows)) * w + (6 * x + j) * w / (6 * N)]
                                        & 255;
                v[y][x] = s / 25;
            }
        int[][] ink = new int[rows][N];
        int votes = 0;
        for (int y = 0; y < rows; y++)
            for (int x = 32; x < 88; x++) {
                int a = v[y][x], l = v[y][x - 12], r = v[y][x + 12];
                if (a < l - 18
                        && a < r - 18
                        && Math.min(l, r) > 103
                        && a <= v[y][x + 1]
                        && a <= v[y][x - 1]) {
                    ink[y][x] = Math.min(80, Math.min(l, r) - a);
                    votes++;
                }
            }
        if (votes < 25) return List.of();
        // Skip ordinary white paper before searching possible spine angles.
        int darkRows = 0;
        for (int[] row : v)
            if (row[N / 2] < 100 || row[N / 4] < 100 || row[3 * N / 4] < 100) darkRows++;
        if (darkRows < 6) return List.of();
        Fold best = null;
        int bestScore = 0;
        for (int y = 21; y <= rows - 21; y += 3)
            for (int x = 43; x <= 77; x++)
                for (int drift = -12; drift <= 12; drift++) {
                    int yes = 0, score = 0;
                    for (int dy = -20; dy <= 20; dy++) {
                        int k = x + (int) Math.round(dy * drift / 40.);
                        int[] row = ink[y + dy];
                        int a = row[k], b = Math.max(row[k - 1], row[k + 1]);
                        if (a + b > 0) yes++;
                        score += Math.max(a, 3 * b / 4);
                    }
                    if (yes >= 25 && score > bestScore) {
                        bestScore = score;
                        best = new Fold(x, y, drift);
                    }
                }
        if (best == null) return List.of();
        best = refine(g, w, h, best);
        int y0 = best.y - 20, y1 = best.y + 20;
        while (y0 > 1 && paper(v[y0 - 1], best.at(y0 - 1))) y0--;
        while (y1 < rows - 1 && paper(v[y1 + 1], best.at(y1 + 1))) y1++;
        int[] leftEdge = new int[41], rightEdge = new int[41];
        for (int i = 0; i < 41; i++) {
            int y = best.y - 20 + i, k = best.at(y);
            leftEdge[i] = edge(v[y], k, -1);
            rightEdge[i] = edge(v[y], k, 1);
        }
        Arrays.sort(leftEdge);
        Arrays.sort(rightEdge);
        int l = leftEdge[26], r = rightEdge[26];
        y0 = Math.max(0, y0 - 15);
        y1 = Math.min(rows, y1 + 5);
        if (best.at(y1) < 24 || best.at(y1) >= N - 24 || l + r > 108) return List.of();
        int dark = 0;
        for (int i = -24; i <= 24; i += 2)
            if (v[Math.min(rows - 1, y1)][best.at(y1) + i] < 100) dark++;
        if (dark < 11 || Math.min(l, r) < 25 || Math.max(l, r) > 1.6 * Math.min(l, r))
            return List.of();
        var a = staffs(g, w, h, best, -l, y0, y1);
        var b = staffs(g, w, h, best, r, y0, y1);
        if (a.score < 48 || b.score < 48 || a.count + b.count < 6) return List.of();
        double seam = (best.x + .5) / N;
        double top = (double) y0 / rows, bottom = (double) y1 / rows;
        double lean = best.drift / 40. * h / w;
        double pivot = (double) best.y / rows;
        double left = Math.max(0, seam - (l + 1.) / N), right = Math.min(1, seam + (r + 1.) / N);
        return List.of(
                new Region(
                        left, top, seam, bottom, 0, new Plane(seam, pivot, lean, a.slope * w / h, a.spacing)),
                new Region(
                        seam,
                        top,
                        right,
                        bottom,
                        0,
                        new Plane(seam, pivot, lean, b.slope * w / h, b.spacing)));
    }

    private static boolean paper(int[] v, int x) {
        if (x < 25 || x >= N - 25) return false;
        return (v[x - 14] > 95 && v[x + 14] > 95 && Math.min(v[x - 14], v[x + 14]) > v[x] + 9);
    }

    private static int edge(int[] v, int x, int d) {
        int k = x + 12 * d, threshold = Math.max(90, v[k] * 63 / 100);
        for (; k > 0 && k < N - 1; k += d) if (v[k] < threshold && v[k + d] < threshold) break;
        return Math.abs(k - x);
    }

    // The narrow crease is sometimes well off the center of the broader binding shadow.
    private static Fold refine(byte[] g, int w, int h, Fold f) {
        double unit = (double) w / N;
        int best = 0;
        Fold result = f;
        for (int drift = f.drift - 3; drift <= f.drift + 3; drift++)
            for (int x = f.x - 7; x <= f.x + 7; x++) {
                int total = 0;
                for (int row = -20; row <= 20; row++) {
                    int y = (int) ((f.y + row + .5) * unit);
                    int i = y * w + (int) ((x + .5 + row * drift / 40.) * unit);
                    int d = (int) (unit * 1.3);
                    int v = g[i] & 255;
                    total += Math.max(0, (g[i - d] & 255) + (g[i + d] & 255) - 2 * v);
                }
                if (total > best) {
                    best = total;
                    result = new Fold(x, f.y, drift);
                }
            }
        return result;
    }

    private record Staff(double slope, int score, int count, double spacing) {}

    // Project in short strips at candidate angles. Require multiple separate groups
    // of five dark lines alternating with four light spaces on each side of the fold.
    private static Staff staffs(byte[] g, int w, int h, Fold fold, int span, int y0, int y1) {
        int scale = Math.max(1, w / 1500);
        double unit = (double) w / N;
        int start = (int) (unit * y0), n = (int) (unit * (y1 - y0)) / scale;
        int window = Math.abs(span) * w / N / scale;
        int[] profile = new int[n];
        int[] evidence = new int[n];
        int[] gaps = new int[n];
        Staff best = new Staff(0, 0, 0, 0);
        int bestQuality = 0;
        int step = span < 0 ? -1 : 1;
        for (int slope = -11; slope <= 11; slope++) {
            for (int offset : new int[] {33, 52, 70}) {
                int x0 = window * offset / 100, side = window / 11;
                for (int y = 0; y < n; y++) {
                    int sum = 0;
                    for (int x = x0 - side; x <= x0 + side; x += 2) {
                        int dx = x * step * scale;
                        int v = start + y * scale + slope * dx / 50;
                        int u =
                                (int)
                                        ((fold.x + .5) * unit
                                                + dx
                                                + (v - fold.y * unit) * fold.drift / 40);
                        if (v < 2 * scale || v >= h - 2 * scale || u < 0 || u >= w) continue;
                        int k = v * w + u;
                        int line = Math.max(g[k - 2 * scale * w] & 255, g[k + 2 * scale * w] & 255);
                        sum += Math.max(0, line - (g[k] & 255));
                    }
                    profile[y] = sum / (side + 1);
                }
                Arrays.fill(evidence, 0);
                for (int gap = 12; gap <= Math.min(window / 10, 80); gap++) {
                    for (int y = 0; y + gap < n; y++) {
                        if (profile[y] < 9 || profile[y + gap] < 9) continue;
                        int low = Math.min(profile[y], profile[y + gap]), space = 0;
                        for (int j = 1; j < 8; j++) {
                            int v = profile[y + (j * gap + 4) / 8];
                            if (j % 2 == 0) low = Math.min(low, v);
                            else space += v;
                        }
                        int signal = low - space / 4;
                        if (signal >= 9 && signal > evidence[y]) {
                            evidence[y] = signal;
                            gaps[y] = gap;
                        }
                    }
                }
                int count = 0, score = 0, strength = 0, weightedGap = 0;
                for (int i = 0; i < n; i++)
                    if (evidence[i] > 0) {
                        int end = Math.min(i + window / 12, n);
                        for (int k = i + 1; k < end; k++) if (evidence[k] > evidence[i]) i = k;
                        count++;
                        score += Math.min(36, evidence[i]);
                        strength += evidence[i];
                        weightedGap += gaps[i] * evidence[i];
                        i += Math.max(window / 13, gaps[i]);
                    }
                // Cap each vote for admission. Use uncapped contrast to discriminate
                // between nearby slopes that found the same number of bold staves.
                int quality = 4 * score + strength;
                if (count >= 2 && score >= 48 && quality > bestQuality) {
                    best = new Staff(slope / 50., score, count, weightedGap / (4. * strength * window));
                    bestQuality = quality;
                }
            }
        }
        return best;
    }
}
