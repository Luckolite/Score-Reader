// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** A rolled chord can put an uninterrupted vertical stroke across one or both staves. */
final class ArpeggioBarline {
    private ArpeggioBarline() {}

    static List<MeasureRegion> join(List<MeasureRegion> bars, byte[] gray, byte[] raw, int w, int h) {
        if (gray == null || raw == null || w <= 0 || h <= 0 || gray.length != (long) w * h
                || raw.length != gray.length) return bars;
        return MeasureRegion.joinAdjacentPairs(bars, (a, b) -> {
            float gap = (b.left() - a.right()) * w;
            if (!(gap >= 9 && gap <= 32 && a.cadenceQuarterBeats() == 0 && b.cadenceQuarterBeats() == 0
                    && Math.abs(a.top() - b.top()) * h < gap && Math.abs(a.bottom() - b.bottom()) * h < gap
                    && (a.right() - a.left()) * w > 5 * gap && (b.right() - b.left()) * w > 5 * gap
                    && (a.bottom() - a.top()) * h > 12 * gap && (a.bottom() - a.top()) * h < 25 * gap)) return false;
            int x = Math.round((a.right() + b.left()) * .5f * w);
            int top = Math.round(a.top() * h), bottom = Math.round(a.bottom() * h);
            if (top < 0 || bottom >= h || x < gap || x + 3 * gap >= w) return false;
            return wave(gray, w, x, top, bottom, gap) && (raw == gray || wave(raw, w, x, top, bottom, gap));
        });
    }

    // Follow both edges independently. Staff lines and crossings may hide
    // part of a wave, but a straight rule with ink on one side cannot qualify.
    private static boolean wave(byte[] plane, int w, int x, int top, int bottom, float gap) {
        int radius = Math.round(.65f * gap);
        int first = -1, last = -1, rows = 0, broad = 0;
        var left = new Edge(gap);
        var right = new Edge(gap);
        for (int y = top; y <= bottom; y++) {
            int start = y * w + x - radius, end = start + 2 * radius;
            int a = start, b = end;
            while (a <= b && (plane[a] & 255) >= 155) a++;
            while (b >= a && (plane[b] & 255) >= 155) b--;
            if (a > b || a > start + radius + .2f * gap || b < end - radius - .2f * gap
                    || a == start || b == end || b - a > .72f * gap) continue;
            if (first < 0 || y - last > .60f * gap) {
                first = y;
                rows = broad = 0;
                left.reset();
                right.reset();
            }
            last = y;
            rows++;
            if (b - a + 1 >= gap * .27f) broad++;
            left.add(a - start);
            right.add(b - start);
            if (last - first >= 3.6f * gap && rows >= .60f * (last - first)
                    && broad * 3 >= rows && Math.min(left.turns, right.turns) * gap >= 1.35f * (last - first)) {
                return shaft(plane, w, x, first, Math.min(bottom, last + Math.round(3 * gap)), gap);
            }
        }
        return false;
    }

    private static boolean shaft(byte[] plane, int w, int x, int top, int bottom, float gap) {
        for (int col = x + Math.round(.85f * gap); col <= x + 2.7f * gap; col++) {
            int run = 0;
            for (int y = top; y <= bottom; y++) {
                run = (plane[y * w + col] & 255) < 155 ? run + 1 : 0;
                if (run >= 2.4f * gap) return true;
            }
        }
        return false;
    }

    private static final class Edge {
        final float step;
        int extreme, direction, turns;
        Edge(float gap) { step = Math.max(2, .14f * gap); }
        void reset() { extreme = -1; direction = turns = 0; }
        void add(int x) {
            if (extreme < 0 || direction * (x - extreme) > 0) extreme = x;
            else if (Math.abs(x - extreme) >= step) {
                if (direction != 0) turns++;
                direction = Integer.signum(x - extreme);
                extreme = x;
            }
        }
    }
}
