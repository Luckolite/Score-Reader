// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** A colon and both figures must belong to one isolated, double-beamed group. */
final class PrintedTupletRatio {
    private PrintedTupletRatio() {}

    static List<ScoreNoteEvent> recover(List<ScoreNoteEvent> notes, List<ScoreNoteEvent> marked,
            List<MeasureRegion> bars, byte[] gray, int w, int h, List<ScoreRestEvent> rests) {
        if (notes == null || marked == null || gray == null || w < 1 || h < 1 || gray.length != (long) w * h || bars == null
                || notes.size() < 3 || notes.size() != marked.size()) return marked;
        for (int i = 1; i < notes.size(); i++)
            if (notes.get(i).measureIndex() < notes.get(i - 1).measureIndex()) return marked;
        List<ScoreNoteEvent> changed = null;
        for (int start = 0, end; start < notes.size(); start = end) {
            var first = notes.get(start);
            int measure = first.measureIndex();
            end = start + 1;
            while (end < notes.size() && notes.get(end).measureIndex() == measure) end++;
            int actual = end - start;
            if (actual < 3 || actual > 7 || measure < 0 || measure >= bars.size()
                    || first.staffCount() != 1 || first.beamCount() != 2) continue;
            int normal = read(notes, marked, start, actual, bars.get(measure), gray, w, h);
            // A rest in another measure cannot change this ratio. A local rest
            // may belong to the group and needs the existing rest-aware clock.
            if (normal == 0 || rests != null && rests.stream().anyMatch(r -> r.measureIndex() == measure)) continue;
            // A visible separator with a missing or conflicting value cannot
            // license playing either adjacent digit as a stand-alone tuplet.
            int n = normal > 0 && normal != actual ? actual : 1;
            for (int j = start; j < end; j++) {
                var event = marked.get(j);
                if (event.tupletDivisor() == n && event.tupletNormalNotes() == (n == 1 ? 1 : normal)) continue;
                if (changed == null) changed = new java.util.ArrayList<>(marked);
                changed.set(j, event.withTupletRatio(n, n == 1 ? 1 : normal));
            }
        }
        return changed == null ? marked : List.copyOf(changed);
    }

    private static int read(List<ScoreNoteEvent> notes, List<ScoreNoteEvent> marked, int start, int count, MeasureRegion bar,
            byte[] gray, int w, int h) {
        float gap = (bar.bottom() - bar.top()) * h / 8;
        int dir = notes.get(start).stemDirection();
        if (gap < 9 || gap > 40 || Math.abs(dir) != 1) return 0;
        float[] x = new float[count], y = new float[count];
        for (int i = 0; i < count; i++) {
            var n = notes.get(start + i);
            if (n.staffCount() != 1 || n.stemDirection() != dir || n.beamCount() != 2
                    || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(n)) return 0;
            x[i] = (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * w;
            y[i] = n.pageY() * h;
        }
        var tips = NestedSextupletPrint.doubleRail(gray, w, h, x, y, gap, dir);
        if (tips == null) return 0;
        float cx = (tips[0][0] + tips[count - 1][0]) * .5f;
        float cap = (tips[0][1] + tips[count - 1][1]) * .5f;
        int left = Math.round(cx - gap * 1.55f), right = Math.round(cx + gap * 1.55f);
        int top = Math.round(cap - gap * (dir > 0 ? 2.65f : -.1f));
        int bottom = Math.round(cap + gap * (dir > 0 ? -.1f : 2.65f));
        // The existing reading can retain an independently matched denominator,
        // but changing it requires the complete ratio to agree at both contrasts.
        int known = marked.get(start).tupletNormalNotes();
        for (int i = start; i < start + count; i++)
            if (marked.get(i).tupletDivisor() != count || marked.get(i).tupletNormalNotes() != known) known = 0;
        int a = ratio(gray, w, h, left, top, right, bottom, gap, count, known, 165);
        if (a == 0) return 0;
        int b = ratio(gray, w, h, left, top, right, bottom, gap, count, known, 125);
        // A light stroke can fragment at the dark cutoff. Confirm a veto
        // at an intermediate contrast, never use that retry to infer timing.
        if ((a < 0 || a == count) && b == 0) {
            int retry = ratio(gray, w, h, left, top, right, bottom, gap, count, known, 145);
            return retry < 0 || retry == count ? -1 : 0;
        }
        if (a == b || b == 0) return b;
        if (known != 0 && (a == known && b == -1 || b == known && a == -1)) return known;
        return -1;
    }

    private static int ratio(byte[] gray, int w, int h, int left, int top, int right, int bottom,
            float gap, int count, int known, int threshold) {
        var graph = RawNumeralComponents.captureWindow(gray, w, h, left, top, right, bottom, threshold);
        if (graph == null) return 0;
        float center = (left + right) * .5f;
        RawNumeralComponents.Component a = null, b = null, upper = null, lower = null;
        for (var c : graph.components()) {
            int cw = c.right - c.left + 1, ch = c.bottom - c.top + 1;
            if (c.top <= top || c.bottom >= bottom) return 0;
            if (c.left <= left || c.right >= right) {
                if (ch > gap * .3f) return 0;
                continue;
            }
            if (cw < gap * .42f && ch < gap * .42f && cw > gap * .11f && ch > gap * .11f
                    && c.size() > cw * ch * .48f && Math.abs((c.left + c.right) * .5f - center) <= gap * .23f) {
                if (upper == null) upper = c;
                else if (lower == null) lower = c;
                else return 0;
            } else if (ch >= gap * .85f && ch <= gap * 1.65f && cw > gap * .33f && cw <= gap * 1.4f) {
                if (c.right < center && a == null) a = c;
                else if (c.left > center && b == null) b = c;
                else return 0;
            } else if (c.size() > 1) return 0;
        }
        if (a != null && b != null && upper != null && lower == null && upper.left > a.right
                && upper.right < b.left && upper.top > a.top && upper.bottom < a.bottom
                && Math.abs(a.top - b.top) < gap * .2f && Math.abs(a.bottom - b.bottom) < gap * .2f
                && (known != 0 || digit(gray, w, a) == count)) return -1;
        if (a == null || b == null || upper == null || lower == null
                || a.right >= Math.min(upper.left, lower.left) || b.left <= Math.max(upper.right, lower.right)
                || Math.abs(a.top - b.top) > gap * .2f || Math.abs(a.bottom - b.bottom) > gap * .2f
                || Math.abs(upper.left + upper.right - lower.left - lower.right) > gap * .22f
                || upper.top <= a.top || lower.bottom >= a.bottom || lower.top <= upper.bottom + 1
                || Math.abs(upper.top + lower.bottom - a.top - a.bottom) > gap * .3f) return 0;
        int normal = digit(gray, w, b);
        // Restrict the weak 2 shape to conventional triplets.
        if (normal == 2 && count != 3) return -1;
        if (normal == known && known != 0) return known;
        return digit(gray, w, a) == count && normal > 0 ? normal : -1;
    }

    private static int digit(byte[] g, int stride, RawNumeralComponents.Component c) {
        int x = c.left, y = c.top, w = c.right - x + 1, h = c.bottom - y + 1;
        if (TupletNumeralShapes.completeFourCrossbar(g, stride, c.size(), x, y, w, h)) return 4;
        int holes = OctaveClefDigit.holes(g, stride, x, y, w, h);
        if (holes == 1) {
            boolean foot = false;
            for (int j = h * 5 / 6; j < h; j++)
                for (int i = 0; i < w / 3; i++)
                    foot |= (g[(y + j) * stride + x + i] & 255) < 165;
            if (!foot && TupletNumeralShapes.looksLikeTwo(g, stride, c.size(), x, c.right, y, c.bottom))
                return 4;
        }
        if (TupletNumeralShapes.looksLikeFive(g, stride, x, y, w, h)) return 5;
        if (TupletNumeralShapes.looksLikeThree(g, stride, x, y, w, h)) return 3;
        if (TupletNumeralShapes.looksLikeSeven(g, stride, x, y, w, h)) return 7;
        if (holes == 1 && (TupletSixGlyph.matches(g, stride, x, y, w, h)
                || TupletSixGlyph.closedCurlSix(g, stride, x, y, w, h)
                || TupletSixGlyph.crossedItalicSix(g, stride, x, y, w, h))) return 6;
        // A broad foot on a 1 is not a 2. Check for a separate upper curl.
        boolean curl = false;
        for (int j = h / 6; j < h * 2 / 5; j++) {
            int last = -1;
            for (int i = 0; i < w; i++) {
                if ((g[(y + j) * stride + x + i] & 255) >= 165) continue;
                if (last != -1 && i - last > w * .2f) curl = true;
                last = i;
            }
        }
        if (curl && holes == 0
                && TupletNumeralShapes.looksLikeTwo(g, stride, c.size(), x, c.right, y, c.bottom))
            for (int j = h * 3 / 4; j < h; j++) {
                int run = 0;
                for (int i = 0; i < w; i++) {
                    run = (g[(y + j) * stride + x + i] & 255) < 165 ? run + 1 : 0;
                    if (run >= w * .64f) return 2;
                }
            }
        return 0;
    }
}
