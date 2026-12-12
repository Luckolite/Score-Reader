// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;

/** Separates a short opening wedge attached to one arm of a complete closing wedge. */
final class NestedHairpinInk {
    private NestedHairpinInk() {}

    record Pair(int innerLeft, int innerRight) {}
    private record Rail(float leftY, float slope) {
        float at(int x) { return leftY + slope * x; }
    }
    private record Residue(Rail rail, int left, int right) {}

    static Pair find(byte[] gray, byte[] original, int width, int[] queue, int count,
            int left, int right, int top, int bottom, int[] upper, int[] lower, float gap) {
        int w = right - left + 1, h = bottom - top + 1;
        if (w < gap * 14 || w > gap * 64 || h < gap || h > gap * 2.1f
                || lower[0] - upper[0] < gap * .72f || lower[0] - upper[0] > gap * 1.5f
                || lower[w - 1] - upper[w - 1] > gap * .24f) return null;
        float tip = (upper[w - 1] + lower[w - 1]) * .5f;
        if (tip - upper[0] < gap * .27f || lower[0] - tip < gap * .27f) return null;
        var outerTop = new Rail(upper[0] + .5f, (tip - upper[0] - .5f) / (w - 1));
        var outerBottom = new Rail(lower[0] - .5f, (tip - lower[0] + .5f) / (w - 1));
        float tolerance = Math.max(1.5f, gap * .095f);
        if (!visible(gray, original, width, left, 0, w - 1, outerTop, outerBottom, tolerance)) return null;
        // Remove only the supported two-arm line from this component, keeping independent ink.
        byte[] residue = new byte[w * h];
        Arrays.fill(residue, (byte) 255);
        for (int i = 0; i < count; i++) {
            int pixel = queue[i], y = pixel / width, x = pixel - y * width - left;
            if (Math.abs(y - outerTop.at(x)) > tolerance && Math.abs(y - outerBottom.at(x)) > tolerance)
                residue[(y - top) * w + x] = 0;
        }
        var graph = RawNumeralComponents.captureLongWindow(residue, w, h, 0, 0, w - 1, h - 1);
        var rails = new ArrayList<Residue>(2);
        for (var part : graph.components()) {
            if (part.right - part.left < gap * 4) continue;
            var rail = fit(part, w, top, gap);
            if (rail == null || rails.size() == 2) return null;
            rails.add(new Residue(rail, part.left, part.right));
        }
        if (rails.size() != 2) return null;
        rails.sort(Comparator.comparingDouble(r -> r.rail().at(r.right())));
        var a = rails.get(0);
        var b = rails.get(1);
        if (a.rail().slope() >= 0 || b.rail().slope() <= 0
                || Math.abs(a.right() - b.right()) > gap * .22f) return null;
        float crossing = (a.rail().leftY() - b.rail().leftY()) / (b.rail().slope() - a.rail().slope());
        int observedShoulder = Math.min(a.left(), b.left());
        int from = Math.max(Math.round(crossing), observedShoulder - Math.round(gap * .24f));
        int to = Math.min(a.right(), b.right());
        float opening = b.rail().at(to) - a.rail().at(to);
        if (Math.abs(from - crossing) > gap * 1.2f || from <= gap * 1.4f || from >= w * .35f || to - from < gap * 7 || to - from > w * .63f
                || from > Math.min(a.left(), b.left()) + gap || opening < gap * .8f || opening > gap * 1.6f
                || !visible(gray, original, width, left, from, to, a.rail(), b.rail(), tolerance)) return null;
        int flank = to + Math.round(gap * .45f);
        if (flank >= w || dark(gray, width, left, flank, a.rail(), tolerance)
                || dark(gray, width, left, flank, b.rail(), tolerance)) return null;
        return new Pair(left + from, left + to);
    }

    private static Rail fit(RawNumeralComponents.Component part, int width, int top, float gap) {
        double sumX = 0, sumY = 0, sumXX = 0, sumXY = 0;
        int n = part.size();
        for (int i = 0; i < n; i++) {
            int p = part.pixel(i), x = p % width, y = top + p / width;
            sumX += x;
            sumY += y;
            sumXX += x * (double) x;
            sumXY += x * (double) y;
        }
        float slope = (float) ((sumXY - sumX * sumY / n) / (sumXX - sumX * sumX / n));
        if (!Float.isFinite(slope) || Math.abs(slope) > .1f) return null;
        var rail = new Rail((float) ((sumY - slope * sumX) / n), slope);
        int aligned = 0;
        for (int i = 0; i < n; i++) {
            int pixel = part.pixel(i);
            if (Math.abs(top + pixel / width - rail.at(pixel % width)) <= gap * .11f) aligned++;
        }
        return aligned >= n * .96f ? rail : null;
    }

    private static boolean visible(byte[] gray, byte[] original, int width, int left,
            int from, int to, Rail a, Rail b, float tolerance) {
        int dark = 0;
        for (int x = from; x <= to; x++)
            if (dark(gray, width, left, x, a, tolerance) && dark(gray, width, left, x, b, tolerance)
                    && (original == null || original == gray
                        || dark(original, width, left, x, a, tolerance) && dark(original, width, left, x, b, tolerance))) dark++;
        return dark >= (to - from + 1) * .97f;
    }

    private static boolean dark(byte[] gray, int width, int left, int x, Rail rail, float tolerance) {
        float center = rail.at(x);
        int first = (int) Math.ceil(center - tolerance);
        int last = (int) Math.floor(center + tolerance);
        for (int y = first; y <= last; y++) {
            int index = y * width + left + x;
            if (index >= 0 && index < gray.length && (gray[index] & 255) < 145) return true;
        }
        return false;
    }
}
