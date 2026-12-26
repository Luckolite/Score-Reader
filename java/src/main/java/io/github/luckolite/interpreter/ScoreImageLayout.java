// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;

/** High-confidence automatic layout. An empty result preserves the ordinary reader. */
final class ScoreImageLayout {
    private ScoreImageLayout() {}

    /** Normalized edges in the input image. Apply counterclockwise quarter turns after cropping. */
    record Region(double left, double top, double right, double bottom, int turns, BookSpread.Plane plane) {
        Region(double left, double top, double right, double bottom, int turns) {
            this(left, top, right, bottom, turns, null);
        }
        double sourceX(double x, double y) { return plane == null ? x : plane.x(x, y); }
        double sourceY(double x, double y) { return plane == null ? y : plane.y(x, y); }
        double analysisX(double x, double y) { return plane == null ? x : plane.inverseX(x, y); }
        double analysisY(double x, double y) { return plane == null ? y : plane.inverseY(x, y); }
    }

    // A small system on a wide white canvas spends most of the preview
    // resolution on paper. Detect the staff before requesting a larger source.
    private static List<Region> inset(byte[] gray, int width, int height, float minimumGap) {
        if (width < 1024 || height < 64 || width > 4096) return List.of();
        int left = width, right = 0, border = width / 12;
        for (int row = 0; row < gray.length; row += width) {
            for (int x = 0; x < left; x++) {
                if ((gray[row + x] & 255) < 236) { left = x; break; }
            }
            if (left < border) return List.of();
            for (int x = width - 1; x >= right; x--) {
                if ((gray[row + x] & 255) < 236) { right = x + 1; break; }
            }
            if (right > width - border) return List.of();
        }
        int span = right - left;
        if (span < .29 * width || span > .82 * width) return List.of();
        int[] rules = new int[10];
        int count = 0, peak = 0, stride = Math.max(1, span / 256);
        for (int y = 0; y < height; y++) {
            int occupied = 0, mass = 0;
            for (int x = left; x < right; x += stride) {
                int tone = gray[y * width + x] & 255;
                if (tone < 220) { occupied++; mass += 255 - tone; }
            }
            if (occupied * stride < .81 * span) { peak = 0; continue; }
            if (peak == 0 && ++count > rules.length) return List.of();
            if (mass > peak) rules[count - 1] = y;
            peak = Math.max(peak, mass);
        }
        if (count != 5 && count != 10) return List.of();
        float gap = (rules[4] - rules[0]) * .25f;
        if (gap < minimumGap || gap > 8.5f || span > .73 * width && gap > 7.5f
                || rules[0] < gap || rules[count - 1] + gap >= height)
            return List.of();
        for (int i = 1; i < count; i++) {
            int spacing = rules[i] - rules[i - 1];
            if (i == 5 ? spacing < 2 * gap : Math.abs(spacing - gap) > .25f * gap) return List.of();
        }
        int padding = Math.round(2.5f * gap);
        return List.of(new Region((left - padding) / (double) width, 0,
                (right + padding) / (double) width, 1, 0));
    }

    static boolean insetSystem(List<Region> regions, int width, int height) {
        if (regions.size() != 1 || width <= 2.15 * height) return false;
        var r = regions.get(0);
        return r.turns() == 0 && r.plane() == null && r.left() > 0 && r.right() < 1;
    }

    static boolean sufficientDetail(Region r, DistantSheet.Original source, int width, int height) {
        if (source == null || source.width() <= width
                || Math.abs((double) source.height() * width / source.width() - height) > 1) return false;
        double fraction = r.right() - r.left();
        double detail = source.width() * fraction;
        int target = Math.min(width, 2048);
        if (source.width() >= 1.4 * width && detail >= target) return true;
        if (source.width() < 1.12 * width || detail < 740) return false;
        // A modestly sharper render can still supply the complete staff.
        // Require the source itself to prove the same inset and margins.
        var proof = inset(source.pixels(), source.width(), source.height(), 6);
        if (proof.size() != 1) return false;
        var original = proof.get(0);
        return Math.abs(r.left() - original.left()) <= .018
                && Math.abs(r.right() - original.right()) <= .018;
    }


    static List<Region> detect(byte[] gray, int width, int height) {
        if (gray == null || width < 400 || height <= 0 || (long) width * height != gray.length) return List.of();
        if (width > 2.15 * height) return inset(gray, width, height, 4);
        if (height < 400 || height > 1.95 * width) return List.of();
        var page = preview(gray, width, height);
        if (width >= 1.06 * height) {
            int gutter = page.gutter();
            if (gutter > 0) {
                int split = (int) Math.round((double) gutter * width / page.width);
                split = refineBinding(gray, width, split);
                var left = bounds(gray, width, height, 0, split);
                var right = bounds(gray, width, height, split, width);
                return List.of(left, right);
            }
        }
        int turn = page.rotation();
        return turn == 0 ? BookSpread.detect(gray, width, height) : List.of(new Region(0, 0, 1, 1, turn));
    }

    // A two-pixel binding can move to the edge of the paper in the preview.
    // Snap only to a narrow column matching a dark frame across the full height.
    static int refineBinding(byte[] gray, int width, int split) {
        int tone = gray[0] & 255;
        if (width <= 1280 || tone > 185 || gray[0] != gray[width - 1]
                || gray[0] != gray[gray.length - width] || gray[0] != gray[gray.length - 1]) return split;
        int radius = (width + 1279) / 1280;
        int best = split, error = 13;
        for (int offset = 0; offset <= 2 * radius; offset++) {
            int x = split + (offset % 2 == 0 ? offset / 2 : -(offset + 1) / 2);
            int delta = 0;
            for (int i = x; i < gray.length && delta < error; i += width) {
                delta = Math.max(delta, Math.abs((gray[i] & 255) - tone));
            }
            if (delta < error) {
                error = delta;
                best = x;
            }
        }
        return best;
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
            } else if (i < n / 250 && Math.abs(mean - outside) > 15) {
                break;
            } else if (mean > outside + 40) {
                if (lo < outside - 10) break;
                // Integrate the two border samples. Bilinear preview filtering shares
                // a fractional paper pixel with its outer neighbour.
                int paper = 0;
                for (int j = 2; j < 30; j++) {
                    int pos = horizontal ? (line + step) * w + l + j * (r - l) / 32
                            : j * h / 32 * w + line + step;
                    paper += a[pos] & 255;
                }
                // A dim or yellowed margin is already paper, even if it never reaches white.
                int inside = Math.max(mean, paper / 28);
                double edge = i + (double) (inside - mean - (previous - outside)) / (inside - outside);
                return start + step * edge;
            } else if (hi - lo > 20 || (mean > outside + 10 && previous > outside + 10)) break;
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
            int best = -1, length = 0, seam = -1, gap = -1;
            int uniform = 0, longest = 0;
            double distance = Double.POSITIVE_INFINITY, strength = 0;
            int background = p[0] & 255;
            boolean centerQuiet = false;
            boolean surround = background == (p[width - 1] & 255)
                    && background == (p[p.length - 1] & 255) && background == (p[p.length - width] & 255);
            int top = height / 16, count = height - 2 * top;
            int right = center + width / 9;
            for (int x = center - width / 9; x <= right; x++) {
                int sum = 0, squares = 0, jumps = 0;
                if (x < right) {
                    for (int i = top * width + x; i < (height - top) * width; i += width) {
                        int v = p[i] & 255;
                        sum += v;
                        squares += v * v;
                        if (Math.abs(v - (p[i - 1] & 255)) >= 12) jumps++;
                    }
                    // Touching scans may have no blank column. Require a sustained tonal step,
                    // not just the disconnected barlines or isolated marks of a single page.
                    double signal = (double) jumps / count - .001 * Math.abs(x - center);
                    if (Math.abs(x - center) <= width * .045 && jumps > count * .65 && signal > strength) {
                        seam = x;
                        strength = signal;
                    }
                    long variance = (long) squares * count - (long) sum * sum;
                    if (x == width / 2) centerQuiet = variance < 100L * count * count;
                    // A flat band matching both borders can separate pages even in an uneven margin.
                    if (variance == 0 && sum == (p[x] & 255) * count && p[x] == p[(height - 1) * width + x]) {
                        uniform = uniform > 0 && p[x] == p[x - 1] ? uniform + 1 : 1;
                        int mid = x + 1 - uniform / 2;
                        if (uniform > longest && Math.abs(mid - center) <= .045 * width) {
                            gap = mid;
                            longest = uniform;
                        }
                    } else uniform = 0;
                    if (variance < 16L * count * count) {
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
            if (longest >= 3 && ((p[gap] & 255) < 255 || seam < 0)) {
                if (Math.abs(gap - width / 2) <= longest / 2 - 1 && seam < 0) return width / 2;
                return gap;
            }
            if (seam > 0) return seam;
            if (best > 0 && centerQuiet && !surround && Math.abs(best - width / 2) <= width / 90) return width / 2;
            return best;
        }

        private boolean staffs(int l, int r) {
            // Retry narrow projected strips for staves tilted in a photo.
            if (staffs(l, r, 19, 0) || staffs(l, r, 11, 0)) return true;
            for (int slope : new int[]{-2, 2, -4, 4}) {
                if (staffs(l, r, 13, slope) || staffs(l, r, 11, slope)) return true;
            }
            return false;
        }

        private boolean staffs(int l, int r, int tile, int slope) {
            int span = r - l;
            for (int offset : new int[]{15, 32, 50, 68, 23, 41, 59, 78}) {
                int left = l + offset * span / 100;
                int[] v = rows(left, left + span * tile / 100, slope);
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

        private int[] rows(int l, int r, int slope) {
            if (slope == 0) return rows(l, r);
            int[] rows = new int[height];
            for (int x = l; x < r; x++) {
                int shift = Math.round((x - l) * slope / 100f);
                int end = Math.min(height - 3, height + shift);
                for (int y = Math.max(3, shift); y < end; y++) rows[y - shift] += ink(y * width + x);
            }
            for (int y = 0; y < height; y++) rows[y] /= r - l;
            return rows;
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

        private static final double MIN_CLEF_MATCH = .48;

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
            if (Math.max(normal, inverted) < .59) {
                normal = portrait.repeatedClef();
                inverted = reverse.repeatedClef();
                if (!(Math.max(normal, inverted) >= .53 && Math.abs(normal - inverted) >= .09)) return 0;
            } else if (Math.abs(normal - inverted) < .07) return 0;
            return (sideways ? 1 : 0) + (inverted > normal ? 2 : 0);
        }

        // Curved or strongly foreshortened staff lines can wash out in a row projection.
        // Instead locate the five onsets at the margin and use their slope as local shear.
        private double repeatedClef() {
            int stride = width * 3 / 10;
            byte[] ink = new byte[stride * height];
            int[] first = new int[height];
            for (int y = 3; y < height - 3; y++) {
                int quiet = 0;
                for (int x = 3; x < stride; x++) {
                    int v = ink(y * width + x);
                    ink[y * stride + x] = (byte) v;
                    if (first[y] == 0 && v > 35 && quiet >= width / 80 && x >= width / 20 && x + 10 < stride) {
                        int support = 0;
                        for (int u = 1; u <= 9; u++)
                            if (ink(y * width + x + u) > 27) support++;
                        if (support >= 5) first[y] = x;
                    }
                    quiet = v < 24 ? quiet + 1 : 0;
                }
            }
            // The compact bass template is too easily confused with partial note clusters here.
            double[][] scores = new double[2][height]; // treble and C clefs only
            int attempts = 0;
            for (int y = 4; y < height - 16; y++) {
                if (first[y] == 0) continue;
                for (int span = 18; span <= width * .065 && y + span < height - 4; span++) {
                    if (first[y + span] == 0 || Math.abs(first[y] - first[y + span]) > .33 * span) continue;
                    double shear = (first[y + span] - first[y]) / (double) span;
                    int hits = 0;
                    for (int i = 1; i < 4; i++) {
                        int line = y + (int) Math.round(i * span / 4.);
                        int x = first[y] + (int) Math.round(i * shear * span / 4.);
                        for (int yy = line - 1; yy <= line + 1; yy++)
                            if (first[yy] != 0 && Math.abs(first[yy] - x) <= 2) { hits++; break; }
                    }
                    if (hits < 2) continue;
                    // Reject isolated marks with no line support farther into the staff.
                    int cross = 0;
                    for (int i = 0; i < 5; i++) {
                        int line = y + (int) Math.round(i * span / 4.);
                        int index = line * stride + first[y] + span;
                        if (first[y] + span < stride && Math.max(ink[index] & 255,
                                Math.max(ink[index - stride] & 255, ink[index + stride] & 255)) > 24) cross++;
                    }
                    if (cross < 3 && hits < 3) continue;
                    // Bound work on dense textures. An incomplete search cannot decide either way.
                    if (++attempts > 320) return Double.NaN;

                    for (int g = 0; g < scores.length; g++) {
                        double value = localMatch(ink, stride, GLYPHS[g], first[y], y, span, shear);
                        scores[g][y] = Math.max(scores[g][y], value);
                    }
                    if (scores[0][y] > .65 || scores[1][y] > .65) {
                        y += span;
                        break;
                    }
                }
            }
            double result = 0;
            for (var group : scores) {
                double[] best = new double[3];
                int last = -height;
                for (int y = 0; y < height; y++) {
                    if (group[y] < MIN_CLEF_MATCH || y - last < width / 20) continue;
                    double local = group[y];
                    for (int v = y + 1; v < Math.min(height, y + width / 20); v++)
                        local = Math.max(local, group[v]);
                    last = y;
                    if (local > best[0]) {
                        best[0] = local;
                        Arrays.sort(best);
                    }
                }
                if (best[0] > 0) result = Math.max(result, (best[0] + best[1] + best[2]) / 3);
            }
            return result;
        }

        private static final double[] CLEF_ASPECTS = {.85, 1, 1.18};

        private double localMatch(byte[] ink, int stride, Glyph glyph, int start, int y, int span, double shear) {
            double best = 0;
            int[] dx = new int[12], dy = new int[glyph.values.length / 12], offsets = new int[dy.length];
            for (int size = span - 1; size <= span + 1; size++) {
                int top = y - (int) Math.round(size * glyph.above / 4.);
                for (int i = 0; i < dy.length; i++)
                    dy[i] = (int) ((i + .5) * size * glyph.height / dy.length);
                if (top < 5 || top + dy[dy.length - 1] >= height - 5) continue;
                for (double aspect : CLEF_ASPECTS) {
                    for (int i = 0; i < dx.length; i++)
                        dx[i] = (int) ((i + .5) * size * glyph.aspect * aspect / dx.length);
                    for (int yy = top - 2; yy <= top + 2; yy++) {
                        for (int j = 0; j < dy.length; j++)
                            offsets[j] = (yy + dy[j]) * stride + (int) Math.round(shear * (yy + dy[j] - y));
                        int left = Math.max(start - 1, span / 2);
                        int right = Math.min(start + span / 3, stride - dx[11] - span / 2 - 1);
                        best = Math.max(best, correlate(ink, glyph, dx, offsets, left, right, 38));
                    }
                }
            }
            return best;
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
                    if (Math.min(earlier, values[y]) > MIN_CLEF_MATCH) best = Math.max(best, (earlier + values[y]) * .5);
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
            for (int i = 0; i < dy.length; i++) dy[i] *= width / 4;
            for (int y = Math.max(3, top - range); y <= end; y++) {
                int pos = y * (width / 4);
                best = Math.max(best, correlate(contrast, glyph, dx, dy, pos + 4,
                        pos + width / 4 - dx[11] - 1, 60));
            }
            return best;
        }

        private static double correlate(byte[] contrast, Glyph glyph, int[] dx, int[] offsets,
                                        int begin, int end, int threshold) {
            double best = 0;
            int focus = offsets[glyph.focus / 12] + dx[glyph.focus % 12];
            for (int pos = begin; pos <= end; pos++) {
                if ((contrast[pos + focus] & 255) < threshold) continue;
                int sum = 0, squares = 0, cross = 0, n = 0;
                for (int offset : offsets) {
                    int b = pos + offset;
                    for (int u : dx) {
                        int a = contrast[b + u] & 255;
                        sum += a;
                        squares += a * a;
                        cross += glyph.values[n++] * a;
                    }
                }
                double variance = squares - (double) sum * sum / n;
                if (variance <= 100 * n) continue;
                double score = (cross - glyph.mean * sum) / Math.sqrt(variance * glyph.energy);
                if (score <= best || score < MIN_CLEF_MATCH) continue;
                if (glyph == GLYPHS[1] && !cClefCurves(contrast, glyph, dx, offsets, pos)) continue;
                best = score;
            }
            return best;
        }

        // A reversed final double bar matches the two uprights of a C clef on every staff.
        // Check the curved half independently so the uprights cannot decide orientation.
        private static boolean cClefCurves(byte[] contrast, Glyph glyph, int[] dx, int[] offsets, int pos) {
            int curveStart = 5;
            int sum = 0, squares = 0, cross = 0, total = 0, energy = 0;
            for (int i = 0; i < offsets.length; i++) {
                int start = pos + offsets[i];
                for (int j = curveStart; j < dx.length; j++) {
                    int a = contrast[start + dx[j]] & 255;
                    int g = glyph.values[i * dx.length + j];
                    sum += a;
                    squares += a * a;
                    cross += a * g;
                    total += g;
                    energy += g * g;
                }
            }
            int n = offsets.length * (dx.length - curveStart);
            double variance = squares - (double) sum * sum / n;
            return variance > 100 * n && cross - (double) sum * total / n
                    >= .35 * Math.sqrt(variance * (energy - (double) total * total / n));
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
