// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Five printed rules in a tightly cropped single system can outlive sparse staff labels. */
final class IsolatedStaffFrame {
    private IsolatedStaffFrame() {}

    record Frame(int top, int bottom, float slope, List<Integer> dividers) {
        float gap() { return (bottom - top) * .25f; }

        boolean enclosed(int width) {
            return dividers.size() >= 4 && dividers.get(0) < width * .12f
                    && dividers.get(dividers.size() - 1) > width * .88f;
        }
    }

    static Frame find(byte[] labels, byte[] gray, int w, int h) {
        if (w < 6L * h || w > 4608 || h < 96 || h > 480 || labels == null || gray == null
                || labels.length != (long) w * h || gray.length != labels.length) return null;
        return fit(labels, gray, w, h);
    }

    // Permit a textured, tilted music strip only when the original paper confirms
    // the interior boundaries of the decoded row independently of model labels.
    static boolean confirmsRow(List<MeasureRegion> bars, byte[] source, int width, int height) {
        if (bars.size() < 3 || width < 6L * height || width > 4608 || height < 96 || height > 480
                || source == null || source.length != (long) width * height) return false;
        Frame frame = fit(null, source, width, height);
        if (frame != null && !frame.enclosed(width))
            frame = recoverOpenRow(frame, new byte[source.length], source, width, height);
        if (frame == null || !frame.enclosed(width) || frame.dividers().size() != bars.size() + 1)
            return false;
        for (int i = 1; i < bars.size(); i++) {
            MeasureRegion a = bars.get(i - 1), b = bars.get(i);
            float x = frame.dividers().get(i);
            float y = (.5f * (frame.top() + frame.bottom()) + frame.slope() * (x - .5f * width)) / height;
            if (a.top() >= y || b.top() >= y || a.bottom() <= y || b.bottom() <= y
                    || Math.abs(a.right() * width - x) > frame.gap()
                    || Math.abs(b.left() * width - x) > frame.gap()) return false;
        }
        return true;
    }


    private static Frame fit(byte[] labels, byte[] gray, int w, int h) {
        int start = w / 18, end = w * 17 / 18;
        int dx = Math.max(2, w / 600), columns = (end - start + dx - 1) / dx;
        int[] rows = new int[h], peak = new int[h];
        int top = 0, bottom = 0, best = 0;
        float slope = 0;
        for (int j = -11; j <= 11; j++) {
            float tilt = j * .002f;
            java.util.Arrays.fill(rows, 0);
            for (int x = start; x < end; x += dx) {
                int shift = Math.round(tilt * (x - w * .5f));
                int lo = Math.max(h / 5, -shift), hi = Math.min(h * 4 / 5, h - shift);
                for (int y = lo, i = (lo + shift) * w + x; y < hi; y++, i += w)
                    if ((gray[i] & 255) < 155) rows[y]++;
            }
            for (int y = h / 5; y < h * 4 / 5; y++)
                peak[y] = Math.max(rows[y], Math.max(rows[y - 1], rows[y + 1]));
            for (int a = Math.round(h * .26f); a < h * .45f; a++) {
                if (peak[a] < columns * .5f) continue;
                for (int b = Math.round(h * .56f); b < h * .75f; b++) {
                    if (b - a < h * .27f || b - a > h * .40f) continue;
                    int min = Math.min(peak[a], peak[b]), sum = peak[a] + peak[b];
                    for (int i = 1; i < 4; i++) {
                        int n = peak[a + (i * (b - a) + 2) / 4];
                        min = Math.min(min, n);
                        sum += n;
                    }
                    if (min < columns * .5f || sum < columns * 2.75f || sum + min <= best) continue;
                    best = sum + min;
                    slope = tilt;
                    top = a;
                    bottom = b;
                }
            }
        }
        if (best == 0) return null;
        float gap = (bottom - top) * .25f;
        int margin = Math.round(.36f * gap);
        var dividers = new ArrayList<Integer>();
        int first = -1;
        for (int x = margin; x < w - margin; x++) {
            int shift = Math.round(slope * (x - w * .5f));
            int y = top + shift, ink = 0;
            if (y >= gap && bottom + shift + gap < h) {
                for (int i = 0, p = y * w + x; i <= bottom - top; i++, p += w)
                    if ((gray[p] & 255) < 160) ink++;
            }
            if (ink >= .94f * (bottom - top + 1)) {
                if (first < 0) first = x;
                continue;
            }
            if (first < 0) continue;
            int u = (first + x - 1) / 2;
            int span = x - first;
            first = -1;
            int offset = Math.round(slope * (u - w * .5f));
            if (span > .48f * gap || !isolated(labels, gray, w, h, u, top + offset, bottom + offset, gap))
                continue;
            if (dividers.isEmpty() || u - dividers.get(dividers.size() - 1) > gap) dividers.add(u);
        }
        return dividers.size() < 3 ? null : new Frame(top, bottom, slope, List.copyOf(dividers));
    }

    /** Recover an open left edge only when the ruled strip and multiple narrow dividers agree. */
    static Frame recoverOpenRow(Frame frame, byte[] labels, byte[] gray, int w, int h) {
        if (frame == null || frame.enclosed(w) || Math.abs(frame.slope()) < .008f
                || frame.dividers().size() < 3 || frame.dividers().get(0) < .12f * w)
            return frame;
        float gap = frame.gap();
        var rules = RuledStripDividers.scan(labels, gray, w, h, frame.top(), gap, frame.slope());
        if (rules.size() < 5 || rules.size() > 16 || rules.get(rules.size() - 1).x() < .90f * w)
            return frame;
        int shared = 0;
        for (int x : frame.dividers())
            if (rules.stream().anyMatch(rule -> Math.abs(rule.x() - x) <= .45f * gap)) shared++;
        if (shared < 3) return frame;
        int firstRule = rules.get(0).x(), window = Math.round(gap * 1.5f);
        int radius = Math.max(1, Math.round(gap * .13f)), left = -1;
        for (int x = 0; x + 3 * window < firstRule && x < .12f * w; x += window / 2) {
            boolean five = true;
            for (int line = 0; line < 5 && five; line++) {
                int seen = 0;
                for (int u = x; u < x + 2 * window; u++) {
                    int center = Math.round(frame.top() + line * gap + frame.slope() * (u - .5f * w));
                    for (int y = Math.max(0, center - radius); y <= Math.min(h - 1, center + radius); y++)
                        if ((gray[y * w + u] & 255) < 165) { seen++; break; }
                }
                five = seen >= 1.5f * window;
            }
            if (five) { left = x; break; }
        }
        if (left < 0 || firstRule - left < 5 * gap) return frame;
        var bars = new ArrayList<Integer>();
        bars.add(left);
        for (var rule : rules) {
            if (rule.x() - bars.get(bars.size() - 1) < 3 * gap) return frame;
            bars.add(rule.x());
        }
        return new Frame(frame.top(), frame.bottom(), frame.slope(), List.copyOf(bars));
    }

    // A stem crossing the staff must not become a bar. Require whitespace
    // on both sides and at least one free end. Reject nearby heads.
    private static boolean isolated(byte[] labels, byte[] gray, int w, int h, int x, int top, int bottom, float gap) {
        int margin = Math.round(.36f * gap);
        if (top < gap || bottom + gap >= h) return false;
        int left = 0, right = 0, heads = 0;
        for (int y = top - margin; y < bottom + margin; y++) {
            int at = y * w + x;
            if (y >= top && y < bottom) {
                if ((gray[at - margin] & 255) < 160) left++;
                if ((gray[at + margin] & 255) < 160) right++;
            }
            for (int i = at - margin; i <= at + margin; i++)
                if (labels != null && labels[i] == OmrMeasurePostProcessor.NOTEHEAD) heads++;
        }
        if (heads > .12f * gap * gap || Math.max(left, right) > .46f * (bottom - top)) return false;
        // A missing semantic head at a shaft end still leaves a dense lobe beside the shaft.
        // Opening braces and clefs can touch the left enclosing rule.
        if (x >= .12f * w) {
            int reach = Math.round(.85f * gap);
            if (x + reach >= w) return false;
            for (int sign = -1; sign <= 1; sign += 2) {
                int run = 0;
                for (int y = top - reach; y <= bottom + reach; y++) {
                    int dark = 0;
                    for (int i = margin; i < reach; i++)
                        if ((gray[y * w + x + sign * i] & 255) < 155) dark++;
                    run = dark > .66f * (reach - margin) ? run + 1 : 0;
                    if (run >= .60f * gap) return false;
                }
            }
        }
        int start = Math.round(gap * .20f), end = Math.round(gap * .75f), outer = 0;
        for (int d = start; d <= end; d++) {
            if ((gray[(top - d) * w + x] & 255) < 150) outer++;
            if ((gray[(bottom + d) * w + x] & 255) < 150) outer++;
        }
        return outer <= 1.30f * (end - start + 1);
    }
}
