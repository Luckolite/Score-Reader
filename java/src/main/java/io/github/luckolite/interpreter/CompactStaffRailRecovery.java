// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** Evidence for two compact printed staves when individual rules split across pixel rows. */
final class CompactStaffRailRecovery {
    private static final int NOTEHEAD = OmrMeasurePostProcessor.NOTEHEAD;
    private static final int RULE_LIMIT = 232;
    private static final int RULE_CONTRAST = 26;
    private static final int PHASE_RADIUS = 2;

    private CompactStaffRailRecovery() {}

    record Frame(int[] rows, int support) {
        int top() { return rows[0]; }
        int bottom() { return rows[4]; }
        float gap() { return (bottom() - top()) / 4f; }
    }

    record Pair(Frame upper, Frame lower, List<Integer> connectors) {
        byte[] geometryRaster(byte[] gray, byte[] source, int width) {
            byte[] result = gray.clone();
            for (Frame staff : new Frame[] {upper, lower}) {
                for (int row : staff.rows()) {
                    int start = row * width;
                    for (int x = 0; x < width; x++) {
                        int pixel = start + x;
                        if (contrast(source, pixel, width) >= RULE_CONTRAST
                                && unsigned(result[pixel]) > 145) result[pixel] = (byte) 145;
                    }
                }
            }
            return result;
        }
    }

    static boolean eligible(byte[] labels, byte[] gray, int width, int height) {
        return width >= 1024 && width <= 1792 && height >= 32 && height <= width * .35f
                && labels != null && gray != null
                && (long) width * height == gray.length && labels.length == gray.length;
    }

    static Pair prove(byte[] labels, byte[] gray, int width, int height) {
        if (!eligible(labels, gray, width, height)) return null;
        int columnBlock = width / 16;
        int[] support = new int[height], strength = new int[height];
        for (int y = PHASE_RADIUS; y < height - PHASE_RADIUS; y++) {
            int start = y * width;
            for (int x = 0; x < width; x++) {
                int delta = contrast(gray, start + x, width);
                if (delta >= RULE_CONTRAST) support[y]++;
                strength[y] += Math.min(96, Math.max(0, delta));
            }
        }
        var peaks = new ArrayList<Integer>();
        boolean[] candidate = new boolean[height];
        for (int y = PHASE_RADIUS; y < height - PHASE_RADIUS; y++) {
            if (support[y] * 4 < width) continue;
            int maximum = support[y];
            for (int near = y - PHASE_RADIUS; near <= y + PHASE_RADIUS; near++)
                maximum = Math.max(maximum, support[near]);
            // Preserve competing pixel phases until the entire staff can be fitted.
            if (support[y] + width * .10f >= maximum) {
                candidate[y] = true;
                peaks.add(y);
            }
        }
        var frames = new ArrayList<Frame>();
        for (int i = 0; i < peaks.size(); i++) {
            int top = peaks.get(i);
            for (int j = i + 4; j < peaks.size(); j++) {
                int span = peaks.get(j) - top;
                if (span < 12) continue;
                if (span > 40) break;
                int[] rows = fitRows(top, top + span, candidate, strength);
                if (rows == null) continue;
                int reliable = commonColumns(gray, width, columnBlock, rows);
                if (reliable >= width * .28f) frames.add(new Frame(rows, reliable));
            }
        }
        frames.sort(Comparator.comparingInt(Frame::support).reversed()
                .thenComparing(Comparator.comparingInt(Frame::top).reversed()));
        var independent = new ArrayList<Frame>(2);
        for (Frame next : frames) {
            if (independent.stream().anyMatch(accepted ->
                    next.top() <= accepted.bottom() && next.bottom() >= accepted.top())) continue;
            if (independent.size() == 2) return null;
            independent.add(next);
        }
        if (independent.size() != 2) return null;
        independent.sort(Comparator.comparingInt(Frame::top));
        Frame upper = independent.get(0), lower = independent.get(1);
        float gap = Math.min(upper.gap(), lower.gap());
        int space = lower.top() - upper.bottom();
        if (space < 1.1f * gap || space > 10 * gap || Math.abs(upper.gap() - lower.gap()) > gap * .21f
                || !(hasHeads(upper, labels, gray, width, height) || hasHeads(lower, labels, gray, width, height))
                || !thinRegularFrame(upper, gray, width, height)
                || !thinRegularFrame(lower, gray, width, height)) return null;
        var joints = connectedRules(upper, lower, gray, labels, width, gap);
        return joints.size() >= 2 ? new Pair(upper, lower, joints) : null;
    }

    private static int[] fitRows(int top, int bottom, boolean[] candidate, int[] strength) {
        float gap = (bottom - top) / 4f;
        int[] rows = {top, 0, 0, 0, bottom};
        for (int i = 1; i < 4; i++) {
            float expected = top + i * gap;
            int best = -1;
            for (int y = (int) Math.ceil(expected - 1.05); y <= expected + 1.05; y++) {
                if (candidate[y] && (best < 0 || strength[y] > strength[best]
                        || strength[y] == strength[best] && Math.abs(y - expected) < Math.abs(best - expected)))
                    best = y;
            }
            if (best < 0 || best - rows[i - 1] < .59f * gap) return null;
            rows[i] = best;
        }
        return bottom - rows[3] < .59f * gap ? null : rows;
    }

    private static int commonColumns(byte[] gray, int width, int block, int[] rows) {
        int count = 0, distributed = 0;
        for (int first = 0; first + block <= width; first += block) {
            int hits = 0;
            for (int x = first; x < first + block; x++) {
                boolean all = true;
                for (int y : rows) {
                    if (contrast(gray, y * width + x, width) < RULE_CONTRAST) {
                        all = false;
                        break;
                    }
                }
                if (all) hits++;
            }
            count += hits;
            if (hits >= block * .28f) distributed++;
        }
        return distributed >= 7 ? count : 0;
    }

    private static boolean hasHeads(Frame frame, byte[] labels, byte[] gray, int width, int height) {
        int first = Math.max(0, Math.round(frame.top() - frame.gap()));
        int last = Math.min(height - 1, Math.round(frame.bottom() + frame.gap()));
        int block = width / 16, distributed = 0;
        for (int x = 0; x + block <= width; x += block) {
            int hits = 0;
            for (int y = first; y <= last && hits < 3; y++) {
                for (int p = y * width + x, end = p + block; p < end; p++)
                    if (labels[p] == NOTEHEAD && unsigned(gray[p]) < 205) hits++;
            }
            if (hits >= 3 && ++distributed >= 4) return true;
        }
        return false;
    }

    private static boolean thinRegularFrame(Frame frame, byte[] gray, int width, int height) {
        int start = Math.max(0, frame.top() - 7), end = Math.min(height - 1, frame.bottom() + 7);
        double[] tone = new double[end - start + 1];
        int[] histogram = new int[256];
        int left = width / 8, right = width * 7 / 8;
        for (int y = start; y <= end; y++) {
            Arrays.fill(histogram, 0);
            for (int x = left; x < right; x++) histogram[unsigned(gray[y * width + x])]++;
            int before = 0, half = right - left;
            for (int v = 0; v < histogram.length; v++) {
                before += histogram[v];
                if (2 * before < half) continue;
                tone[y - start] = v;
                if (2 * before == half) {
                    int next = v + 1;
                    while (histogram[next] == 0) next++;
                    tone[y - start] = (v + next) * .5;
                }
                break;
            }
        }
        double[] orderedTones = tone.clone();
        Arrays.sort(orderedTones);
        double lightPaper = orderedTones[(int) Math.floor((orderedTones.length - 1) * .90)];
        int broadRules = 0;
        double mean = 0, trend = 0;
        double[] phase = new double[5], mass = new double[5];
        for (int i = 0; i < 5; i++) {
            int center = frame.rows()[i] - start;
            if (center <= 1 || center >= tone.length - 2) return false;
            int best = center - 1;
            for (int j = center; j <= center + 1; j++)
                if (tone[j] < tone[best]) best = j;
            if (best < 2 || best >= tone.length - 2) return false;
            double v = tone[best], a = tone[best - 1], b = tone[best + 1];
            int halfWidth = 0;
            for (int y = best - 2; y <= best + 2; y++)
                if (tone[y] <= (lightPaper + v) * .5) halfWidth++;
            if (halfWidth >= 3 && ++broadRules >= 3) return false;
            double curve = a + b - 2 * v;
            double at = best + (curve > 0 ? .5 * (a - b) / curve : 0);
            int lo = Math.max(0, (int) Math.round(at - frame.gap() / 2));
            int hi = Math.min(tone.length - 1, (int) Math.round(at + frame.gap() / 2));
            double paper = (tone[lo] + tone[hi]) * .5;
            double depth = Math.max(1, paper - v);
            mass[i] = 1 + (Math.max(0, paper - a) + Math.max(0, paper - b)) / depth;
            phase[i] = at;
            mean += at / 5;
            trend += (i - 2) * at / 10;
        }
        Arrays.sort(mass);
        if (mass[2] > 2.22) return false;
        for (int i = 0; i < 5; i++)
            if (Math.abs(phase[i] - mean - (i - 2) * trend) > .52) return false;
        return true;
    }

    private static List<Integer> connectedRules(Frame a, Frame b, byte[] gray, byte[] labels, int width, float gap) {
        int reach = Math.max(3, Math.round(gap * .65f));
        int first = Math.max(reach, Math.round(width * .025f));
        int last = Math.min(width - reach, Math.round(width * .99f));
        int previous = -width, firstOfCluster = -1;
        var clusters = new ArrayList<Integer>();
        for (int x = first; x < last; x++) {
            int dark = 0, heads = 0;
            for (int y = a.bottom() + 1; y < b.top(); y++) {
                int p = y * width + x;
                if (axisInk(gray, p, reach)) dark++;
                for (int at = p - 1; at <= p + 1; at++) if (labels[at] == NOTEHEAD) heads++;
            }
            int span = b.top() - a.bottom() - 1;
            if (heads > 1 || dark < span * .83f
                    || !staffInterspaces(a, gray, x, width, reach)
                    || !staffInterspaces(b, gray, x, width, reach)) continue;
            if (x - previous >= 3 * gap) {
                if (firstOfCluster >= 0) clusters.add((firstOfCluster + previous) / 2);
                firstOfCluster = x;
            }
            previous = x;
        }
        if (firstOfCluster >= 0) clusters.add((firstOfCluster + previous) / 2);
        return List.copyOf(clusters);
    }

    private static boolean staffInterspaces(Frame frame, byte[] gray, int x, int width, int reach) {
        int area = 0, dark = 0;
        for (int line = 1; line < 5; line++) {
            for (int y = frame.rows()[line - 1] + 2; y <= frame.rows()[line] - 2; y++) {
                area++;
                if (axisInk(gray, y * width + x, reach)) dark++;
            }
        }
        return dark >= Math.max(2, area * .64f);
    }

    private static boolean axisInk(byte[] gray, int pixel, int reach) {
        int ink = Math.min(unsigned(gray[pixel]), Math.min(unsigned(gray[pixel - 1]), unsigned(gray[pixel + 1])));
        return ink <= 225 && Math.min(unsigned(gray[pixel - reach]), unsigned(gray[pixel + reach])) - ink >= 24;
    }

    private static int contrast(byte[] gray, int pixel, int width) {
        int ink = unsigned(gray[pixel]);
        if (ink > RULE_LIMIT) return 0;
        int offset = PHASE_RADIUS * width;
        return Math.min(unsigned(gray[pixel - offset]), unsigned(gray[pixel + offset])) - ink;
    }

    private static int unsigned(byte pixel) { return pixel & 255; }
}
