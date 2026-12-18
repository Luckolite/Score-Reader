// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;

/** High-confidence automatic layout. An empty result preserves the ordinary reader. */
final class ScoreImageLayout {
    private ScoreImageLayout() {}

    /** Normalized edges in the input image. Apply counterclockwise quarter turns after cropping. */
    record Region(double left, double top, double right, double bottom, int turns) {}

    static List<Region> detect(byte[] gray, int width, int height) {
        if (gray == null || width < 400 || height < 400 || (long) width * height != gray.length
                || width > 2.15 * height || height > 1.95 * width) return List.of();
        var page = preview(gray, width, height);
        if (width >= 1.06 * height) {
            int gutter = page.gutter();
            if (gutter > 0) {
                int split = (int) Math.round((double) gutter * width / page.width);
                var left = bounds(gray, width, height, 0, split);
                var right = bounds(gray, width, height, split, width);
                return List.of(left, right);
            }
        }
        int turn = page.rotation();
        return turn == 0 ? List.of() : List.of(new Region(0, 0, 1, 1, turn));
    }

    private static Raster preview(byte[] gray, int width, int height) {
        double scale = Math.max(1, Math.max(width, height) / 1280.0);
        int w = (int) Math.round(width / scale), h = (int) Math.round(height / scale);
        if (w == width && h == height) return new Raster(gray, w, h);
        byte[] pixels = new byte[w * h];
        int[] index = new int[w], weight = new int[w];
        for (int x = 0; x < w; x++) {
            double value = (x + .5) * width / w - .5;
            index[x] = Math.min(width - 2, (int) value);
            weight[x] = (int) Math.round(256 * (value - index[x]));
        }
        for (int y = 0; y < h; y++) {
            double value = (y + .5) * height / h - .5;
            int row = Math.min(height - 2, (int) value);
            int fy = (int) Math.round(256 * (value - row));
            for (int x = 0; x < w; x++) {
                int p = row * width + index[x], fx = weight[x];
                int a = (gray[p] & 255) * (256 - fx) + (gray[p + 1] & 255) * fx;
                int b = (gray[p + width] & 255) * (256 - fx) + (gray[p + width + 1] & 255) * fx;
                pixels[y * w + x] = (byte) ((a * (256 - fy) + b * fy + 32768) >> 16);
            }
        }
        return new Raster(pixels, w, h);
    }

    // Trim only a distinct, uniform dark surround. A white seam stays in the margin.
    private static Region bounds(byte[] a, int w, int h, int l, int r) {
        double left = edge(a, w, h, l, r, false, false);
        double right = edge(a, w, h, l, r, false, true);
        double top = edge(a, w, h, l, r, true, false);
        double bottom = edge(a, w, h, l, r, true, true);
        return new Region(left / w, top / h, right / w, bottom / h, 0);
    }

    private static double edge(byte[] a, int w, int h, int l, int r, boolean horizontal, boolean reverse) {
        int n = horizontal ? h : r - l, base = horizontal ? 0 : l;
        int start = reverse ? base + n : base;
        int step = reverse ? -1 : 1;
        int outside = -1, previous = -1;
        for (int i = 0; i < n / 8; i++) {
            int line = start + (reverse ? -1 : 0) + step * i;
            int sum = 0, lo = 255, hi = 0;
            for (int j = 2; j < 30; j++) {
                int pos = horizontal ? line * w + l + j * (r - l) / 32 : j * h / 32 * w + line;
                int tone = a[pos] & 255;
                sum += tone;
                lo = Math.min(lo, tone);
                hi = Math.max(hi, tone);
            }
            int mean = sum / 28;
            if (i == 0) {
                if (hi - lo > 12 || mean > 185) break;
                outside = mean;
            } else if (mean > outside + 40) {
                if (i < n / 250 || lo < outside - 10) break;
                // Integrate the two border samples. Bilinear preview filtering shares
                // a fractional paper pixel with its outer neighbour.
                double edge = i + (255.0 - mean - (previous - outside)) / (255.0 - outside);
                return start + step * edge;
            } else if (hi - lo > 20) break;
            previous = mean;
        }
        return start;
    }

    private record Raster(byte[] p, int width, int height) {
        private int ink(int i) {
            int tone = p[i] & 255;
            if (tone >= 232) return 0;
            return Math.max(0, Math.max(Math.max(p[i - 3] & 255, p[i + 3] & 255),
                    Math.max(p[i - 3 * width] & 255, p[i + 3 * width] & 255)) - tone);
        }

        // Long horizontal runs must end independently on both sides of a sustained quiet band.
        int gutter() {
            int[] columns = new int[width + 1];
            for (int y = 4; y < height - 4; y++) {
                int first = -1, last = -1;
                for (int x = 3; x < width - 3; x++) {
                    int i = y * width + x;
                    if (ink(i) > 24 || ink(i - width) > 24 || ink(i + width) > 24) {
                        if (first < 0) first = x;
                        last = x;
                    } else if (first >= 0 && x - last >= 4) {
                        if (last - first >= 22) {
                            columns[first]++;
                            columns[last + 1]--;
                        }
                        first = -1;
                    }
                }
            }
            for (int i = 1; i < width; i++) columns[i] += columns[i - 1];
            int a = (int) (.29 * width), b = width - a;
            int level = Math.min(median(columns, width / 10, a), median(columns, b, width - width / 10));
            if (level < 12) return -1;
            int run = 0, longest = 0, center = 0;
            for (int i = a; i < b; i++) {
                run = columns[i] < .17 * level ? run + 1 : 0;
                if (run > longest) {
                    longest = run;
                    center = i - run / 2;
                }
            }
            if (longest < .014 * width || longest > .25 * width || Math.abs(center - width / 2) > .14 * width)
                return -1;
            int split = quietColumn(center);
            if (split < 0 || !staffs(0, split) || !staffs(split, width)) return -1;
            return split;
        }

        private static int median(int[] values, int from, int to) {
            int[] copy = Arrays.copyOfRange(values, from, to);
            Arrays.sort(copy);
            return copy[copy.length / 2];
        }

        private int quietColumn(int center) {
            int best = -1, length = 0;
            double distance = Double.POSITIVE_INFINITY;
            int top = height / 16, count = height - 2 * top;
            int right = Math.min(width, center + width / 9);
            for (int x = Math.max(0, center - width / 9); x <= right; x++) {
                int sum = 0, squares = 0;
                if (x < right) {
                    for (int i = top * width + x; i < (height - top) * width; i += width) {
                        int v = p[i] & 255;
                        sum += v;
                        squares += v * v;
                    }
                    if ((long) squares * count - (long) sum * sum < 16L * count * count) {
                        length++;
                        continue;
                    }
                }
                if (length >= width * .005) {
                    int mid = x - length / 2;
                    double score = Math.abs(mid - center) + .16 * Math.abs(mid - width / 2) - .10 * length;
                    if (score < distance && Math.abs(mid - center) <= width * .045) {
                        best = mid;
                        distance = score;
                    }
                }
                length = 0;
            }
            return best;
        }

        private boolean staffs(int l, int r) {
            // A narrower second pass keeps gently sloped staves from blurring into one band.
            return staffs(l, r, 19) || staffs(l, r, 11);
        }

        private boolean staffs(int l, int r, int tile) {
            int span = r - l;
            for (int offset : new int[]{15, 32, 50, 68}) {
                int left = l + offset * span / 100;
                int[] v = rows(left, left + span * tile / 100);
                int first = -1;
                for (int y = 4; y < height - 15; y++) {
                    if (v[y] < 24 || v[y] <= v[y - 1] || v[y] < v[y + 1]) continue;
                    for (int gap = 3; gap <= .019 * span && y + 4 * gap < height - 2; gap++) {
                        if (v[y + gap] < 24 || !rules(v, y, gap)) continue;
                        // Six-line tabs and uninterrupted graph paper are not evidence for a split.
                        double extra = Math.max(22, .65 * Math.min(v[y], v[y + gap]));
                        if (peak(v, y - gap) > extra || peak(v, y + 5 * gap) > extra) continue;
                        if (first < 0) first = y;
                        if (y - first > .09 * span) return true;
                    }
                }
            }
            return false;
        }

        private static int peak(int[] v, int y) {
            if (y <= 0 || y >= v.length - 1) return 0;
            return Math.max(v[y], Math.max(v[y - 1], v[y + 1]));
        }

        private boolean rules(int[] v, int y, int gap) {
            int threshold = Math.min(v[y], v[y + gap]);
            for (int j = 1; j <= 4; j++) {
                int line = y + j * gap;
                if (peak(v, line) < Math.max(23, threshold * .45) || v[line - gap / 2] > threshold * .70) return false;
            }
            return true;
        }

        private int[] rows(int l, int r) {
            int[] result = new int[height];
            for (int y = 3; y < height - 3; y++) {
                int sum = 0;
                for (int x = l; x < r; x++) sum += ink(y * width + x);
                result[y] = sum / (r - l);
            }
            return result;
        }

        private Raster turn() {
            byte[] out = new byte[p.length];
            for (int y = 0; y < height; y++)
                for (int x = 0; x < width; x++) out[(width - 1 - x) * height + y] = p[y * width + x];
            return new Raster(out, height, width);
        }

        private Raster reverse() {
            byte[] out = new byte[p.length];
            for (int i = 0; i < p.length; i++) out[i] = p[p.length - 1 - i];
            return new Raster(out, width, height);
        }

        int rotation() {
            // Long rules establish the axis. Require independent agreement on handedness.
            int vertical = 0, horizontal = 0;
            int[] column = new int[width];
            for (int y = 3; y < height - 3; y++) {
                int streak = 0;
                for (int x = 3; x < width - 3; x++) {
                    if (ink(y * width + x) > 28) {
                        if (++streak >= 24) horizontal++;
                        if (++column[x] >= 24) vertical++;
                    } else {
                        streak = 0;
                        column[x] = 0;
                    }
                }
            }
            if (Math.max(vertical, horizontal) < Math.max(500, Math.min(vertical, horizontal) * 1.7)) return 0;
            boolean sideways = vertical > horizontal;
            Raster portrait = sideways ? turn() : this;
            double normal = portrait.opening(20, 30);
            if (normal >= .68 && !sideways) return 0;
            var reverse = portrait.reverse();
            double inverted = reverse.opening(20, 30);
            if (Math.max(normal, inverted) < .59) {
                normal = Math.max(normal, portrait.opening(14, 19));
                inverted = Math.max(inverted, reverse.opening(14, 19));
            }
            if (Math.max(normal, inverted) < .59 || Math.abs(normal - inverted) < .07) return 0;
            return (sideways ? 1 : 0) + (inverted > normal ? 2 : 0);
        }

        // Local rule positions supply a handful of plausible glyph sizes and baselines.
        // Confirm a matching clef on two distinct rows to avoid turning music on one stray mark.
        private double opening(int from, int to) {
            int[] rows = rows(width * from / 100, width * to / 100);
            double best = 0;
            byte[] contrast = new byte[height * (width / 4)];
            for (int y = 3; y < height - 3; y++) {
                for (int x = 3; x < width / 4; x++)
                    contrast[y * (width / 4) + x] = (byte) ink(y * width + x);
            }
            double[][] scores = new double[GLYPHS.length][height];
            for (int y = 4; y < height - 16; y++) {
                if (rows[y] < 22 || rows[y] <= rows[y - 1] || rows[y] < rows[y + 1]) continue;
                for (int span = 14; span <= width * .065 && y + span < height - 4; span++) {
                    if (rows[y + span] < 22 || rows[y + span] < rows[y + span - 1]
                            || rows[y + span] <= rows[y + span + 1]) continue;
                    double gap = span / 4.;
                    if (gap < .004 * width) continue;
                    int hits = 0;
                    for (int j = 1; j < 4; j++) {
                        int line = y + (int) Math.round(gap * j);
                        if (Math.max(rows[line], Math.max(rows[line - 1], rows[line + 1])) > 22
                                && rows[y + (int) Math.round((j - .5) * gap)] < 42) hits++;
                    }
                    if (hits < 3) continue;
                    for (int g = 0; g < GLYPHS.length; g++) {
                        var glyph = GLYPHS[g];
                        int top = y - (int) Math.round(gap * glyph.above);
                        for (int size = span - 1; size <= span + 1; size++) {
                            double value = match(contrast, glyph, size, top, (int) Math.max(2, gap * .43));
                            scores[g][y] = Math.max(scores[g][y], value);
                        }
                    }
                    y += span / 3;
                    break;
                }
            }
            for (double[] values : scores) {
                double earlier = 0;
                int space = Math.max(50, width / 10);
                for (int y = space; y < height; y++) {
                    earlier = Math.max(earlier, values[y - space]);
                    if (Math.min(earlier, values[y]) > .48) best = Math.max(best, (earlier + values[y]) * .5);
                }
            }
            return best;
        }

        // Normalized correlation on the template grid, independent of local contrast.
        private double match(byte[] contrast, Glyph glyph, int size, int top, int range) {
            int[] dx = new int[12], dy = new int[glyph.values.length / 12];
            for (int i = 0; i < dx.length; i++)
                dx[i] = (int) ((i + .5) * size * glyph.aspect / dx.length);
            for (int i = 0; i < dy.length; i++)
                dy[i] = (int) ((i + .5) * size * glyph.height / dy.length);
            double best = 0;
            int end = Math.min(height - dy[dy.length - 1] - 4, top + range);
            for (int y = Math.max(3, top - range); y <= end; y++) {
                for (int x = 4; x + dx[11] < width / 4; x++) {
                    int pos = y * (width / 4) + x;
                    if ((contrast[pos + dy[glyph.focus / 12] * (width / 4) + dx[glyph.focus % 12]] & 255) < 60) continue;
                    int sum = 0, squares = 0, cross = 0, n = 0;
                    for (int v : dy) {
                        int b = pos + v * (width / 4);
                        for (int u : dx) {
                            int a = contrast[b + u] & 255;
                            sum += a;
                            squares += a * a;
                            cross += glyph.values[n++] * a;
                        }
                    }
                    double variance = squares - (double) sum * sum / n;
                    if (variance > 100 * n)
                        best = Math.max(best, (cross - glyph.mean * sum) / Math.sqrt(variance * glyph.energy));
                }
            }
            return best;
        }
    }

    // 12-column ink samples of Bravura U+E050, U+E05C and U+E062, rendered at 300 px,
    // Lanczos-reduced to 12 columns and rounded to nine steps (Bravura OFL).
    private static final class Glyph {
        final double aspect, height, above, mean, energy;
        final int[] values;
        final int focus; // Dark interior pixel used to reject empty candidates cheaply.

        Glyph(double aspect, double height, double above, int focus, String samples) {
            this.aspect = aspect;
            this.height = height;
            this.above = above;
            this.focus = focus;
            values = samples.chars().map(c -> c - '0').toArray();
            mean = Arrays.stream(values).average().orElse(0);
            energy = Arrays.stream(values).mapToDouble(i -> (i - mean) * (i - mean)).sum();
        }
    }

    private static final Glyph[] GLYPHS = {
        new Glyph(.674, 1.76, 1.55, 10 * 12 + 5,
                "000000066000000000599300000001997700000004920610000006500520000007200720"
                        + "000007103910000006029700000005489300000006997000000069981000000699810000"
                        + "006997600000049950610000299500530000596004898610881069999981960298574896"
                        + "940491060188850380061069470172063058074015143083016520036640000356568200"
                        + "000000006000000000006100001683006200005998005300006998006200002961036000"
                        + "000465661000"),
        new Glyph(.70, 1.013, .025, 4 * 12 + 1,
                "992502546730992618810792992618940497992612410499992610000498992604300596"
                        + "992606822881992649745410992799200000992649745410992606822881992604300596"
                        + "992610000498992612410499992618940497992618810792992502546730"),
        new Glyph(.693, .90, .04, 5 * 12 + 7,
                "015668610000162003981033640000696099899500499123899910399300599800399300"
                        + "045200399278000000498067000000696000000001892000000004950000000019600000"
                        + "000186000000002850000000047300000000540000000000")
    };
}
