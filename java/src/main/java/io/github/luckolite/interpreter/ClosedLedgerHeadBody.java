// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Complete body evidence for the additional remote upper-ledger acquisition route. */
final class ClosedLedgerHeadBody {
    private ClosedLedgerHeadBody() {}

    private record Pocket(int left, int top, int right, int bottom, int area) {}

    static boolean proved(
            byte[] g,
            int w,
            int h,
            int left,
            int top,
            int right,
            int bottom,
            float gap,
            int[] stem) {
        if (g == null
                || w < 1
                || h < 1
                || g.length != (long) w * h
                || !Float.isFinite(gap)
                || gap < 6
                || left < 1
                || right >= w - 1
                || top < 1
                || bottom >= h - 1) return false;
        int bw = right - left + 1, bh = bottom - top + 1;
        if (bw < gap * .8f
                || bw > gap * 1.8f
                || bh < gap * .55f
                || bh > gap * 1.3f
                || (long) bw * bh > 4096) return false;
        int inset = Math.max(1, Math.round(bw * .25f));
        for (int x = left + inset; x <= right - inset; x++)
            if ((g[(top - 1) * w + x] & 255) < 225 || (g[(bottom + 1) * w + x] & 255) < 225)
                return false;
        int corners = 0;
        for (int y : new int[] {top, bottom})
            for (int x : new int[] {left + 1, right - 1})
                if ((g[y * w + x] & 255) < 225) {
                    if (++corners > 1
                            || stem == null
                            || stem.length != 3
                            || Math.abs(stem[0] - x) > Math.max(1, Math.round(gap * .16f))
                            || (y == top
                                    ? stem[2] >= 0 || stem[1] >= top
                                    : stem[2] <= 0 || stem[1] <= bottom)) return false;
                }
        int[] rows = new int[bh];
        int total = 0, peak = 0;
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++)
                if ((g[y * w + x] & 255) < 165) {
                    rows[y - top]++;
                    total++;
                    peak = Math.max(peak, rows[y - top]);
                }
        int edge = Math.max(0, Math.round(bh * .12f));
        if (total >= bw * bh * .48f
                && peak >= bw * .75f
                && rows[edge] <= Math.round(peak * .86f)
                && rows[bh - 1 - edge] <= Math.round(peak * .86f)) return true;
        if (total < bw * bh * .22f) return false;
        int margin = Math.max(2, Math.round(gap * .5f)),
                x0 = Math.max(0, left - margin),
                x1 = Math.min(w - 1, right + margin),
                y0 = Math.max(0, top - margin),
                y1 = Math.min(h - 1, bottom + margin),
                cw = x1 - x0 + 1,
                size = cw * (y1 - y0 + 1);
        boolean[] seen = new boolean[size];
        int[] q = new int[size];
        List<Pocket> pockets = new ArrayList<>();
        for (int seed = 0; seed < size; seed++) {
            if (seen[seed] || (g[(y0 + seed / cw) * w + x0 + seed % cw] & 255) <= 150) continue;
            int read = 0, n = 1;
            q[0] = seed;
            seen[seed] = true;
            boolean boundary = false;
            int minX = w, maxX = 0, minY = h, maxY = 0;
            while (read < n) {
                int z = q[read++], x = x0 + z % cw, y = y0 + z / cw;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                boundary |= x == x0 || x == x1 || y == y0 || y == y1;
                for (int d = 0; d < 4; d++) {
                    int xx = x + (d == 0 ? -1 : d == 1 ? 1 : 0),
                            yy = y + (d == 2 ? -1 : d == 3 ? 1 : 0);
                    if (xx < x0 || xx > x1 || yy < y0 || yy > y1) continue;
                    int at = (yy - y0) * cw + xx - x0;
                    if (!seen[at] && (g[yy * w + xx] & 255) > 150) {
                        seen[at] = true;
                        q[n++] = at;
                    }
                }
            }
            if (!boundary && minX > left && maxX < right && minY > top && maxY < bottom)
                pockets.add(new Pocket(minX, minY, maxX, maxY, n));
        }
        for (Pocket a : pockets) {
            if (normal(a, left, top, right, bottom, gap)) return true;
            for (Pocket b : pockets) {
                if (a.bottom >= b.top) continue;
                int first = a.bottom + 1, last = b.top - 1;
                if (last < first || last - first + 1 > Math.max(1, Math.round(gap * .25f)))
                    continue;
                int overlap = Math.min(a.right, b.right) - Math.max(a.left, b.left) + 1;
                if (overlap < Math.min(a.right - a.left + 1, b.right - b.left + 1) * .75f) continue;
                int flank = Math.max(1, Math.round(gap * .3f));
                if (left - flank < 0 || right + flank >= w) continue;
                boolean rule = true;
                for (int y = first; y <= last && rule; y++) {
                    int l = 0, r = 0;
                    for (int d = 1; d <= flank; d++) {
                        if ((g[y * w + left - d] & 255) < 150
                                && ShadedLedgerRule.thin(g, w, h, left - d, y, gap)) l++;
                        if ((g[y * w + right + d] & 255) < 150
                                && ShadedLedgerRule.thin(g, w, h, right + d, y, gap)) r++;
                    }
                    if (Math.min(l, r) < flank * .8f) rule = false;
                }
                if (!rule) continue;
                Pocket joined =
                        new Pocket(
                                Math.min(a.left, b.left),
                                a.top,
                                Math.max(a.right, b.right),
                                b.bottom,
                                a.area + b.area + overlap * (last - first + 1));
                if (normal(joined, left, top, right, bottom, gap)) return true;
            }
        }
        return false;
    }

    /** A model may omit one raw oval tip; the original complete-body proof stays authoritative. */
    static boolean provedModelBoundary(
            byte[] g, int w, int h, int left, int top, int right, int bottom, float gap, int[] stem) {
        if (proved(g, w, h, left, top, right, bottom, gap, stem)) return true;
        if (g == null || g.length != (long) w * h || !Float.isFinite(gap) || gap < 6
                || left < 1 || right >= w - 1 || top < 2 || bottom >= h - 2
                || right < left || bottom < top || (long) (right - left + 1) * (bottom - top + 1) > 4096
                || stem == null || stem.length != 3 || Math.abs(stem[2]) != 1) return false;
        int shaftEdge = stem[2] > 0 ? left : right;
        if (Math.abs(stem[0] - shaftEdge) > Math.max(1, Math.round(gap * .16f))
                || (stem[2] > 0 ? stem[1] - bottom : top - stem[1]) < gap * 2.3f) return false;
        int rawBody = 0;
        for (int y = top; y <= bottom; y++) for (int x = left; x <= right; x++)
            if ((g[y * w + x] & 255) < 165) rawBody++;
        if (rawBody < 3) return false;
        boolean above = connectedTip(g, w, left, top, right, bottom, gap, stem, -1)
                && proved(g, w, h, left, top - 1, right, bottom, gap, stem);
        boolean below = connectedTip(g, w, left, top, right, bottom, gap, stem, 1)
                && proved(g, w, h, left, top, right, bottom + 1, gap, stem);
        // A bounded unique model edge is different from searching for a more convenient box.
        return above != below;
    }

    private static boolean connectedTip(
            byte[] g, int w, int left, int top, int right, int bottom, float gap, int[] stem,
            int direction) {
        int outside = direction < 0 ? top - 1 : bottom + 1;
        int inside = direction < 0 ? top : bottom;
        int first = -1, last = -1, count = 0;
        for (int x = left; x <= right; x++) {
            if (direction == stem[2]
                    && Math.abs(x - stem[0]) <= Math.max(1, Math.round(gap * .12f))) continue;
            if ((g[outside * w + x] & 255) >= 225) continue;
            if ((g[inside * w + x] & 255) >= 225) return false;
            if (first < 0) first = x;
            last = x;
            count++;
        }
        return count > 0 && first > left && last < right
                && last - first + 1 == count && count <= Math.round((right - left + 1) * .75f);
    }

    private static boolean normal(Pocket p, int left, int top, int right, int bottom, float gap) {
        int pw = p.right - p.left + 1, ph = p.bottom - p.top + 1;
        return pw >= gap * .45f
                && pw <= gap * 1.65f
                && ph >= gap * .4f
                && ph <= gap * 1.05f
                && p.area >= pw * ph * .45f
                && Math.abs((p.left + p.right - left - right) * .5f) <= gap * .2f
                && Math.abs((p.top + p.bottom - top - bottom) * .5f) <= gap * .2f;
    }

    /** A wide ledger may own all but the crown of a filled head in the symbol mask.
     * Require continuous bilateral ink, a solid cap and a separate descending shaft. */
    static int crossedCrown(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int x, int y, float gap) {
        if (labels == null || gray == null || raw == null || gray == raw
                || labels.length != (long) w * h || raw.length != labels.length || gray.length != labels.length
                || !(gap >= 9 && gap <= 36) || x < 2.6f * gap || x + 2.6f * gap >= w
                || y < gap || y + 6 * gap >= h) return -1;
        int wing = Math.round(gap * 1.1f);
        int first = -1, last = -1;
        for (int row = y; row <= y + .75f * gap; row++) {
            int at = row * w + x, k = -wing;
            for (; k <= wing; k++) {
                if ((raw[at + k] & 255) >= 155 || (gray[at + k] & 255) >= 150) break;
            }
            if (k <= wing) continue;
            if (first < 0) first = row;
            else if (row != last + 1) return -1;
            last = row;
        }
        if (first <= y || last - first + 1 < gap * .15f || last - first + 1 > gap * .4f) return -1;
        int cy = Math.round((first + last) * .5f), border = Math.round(gap * 2.3f);
        if (cy - y < .15f * gap || cy - y > .55f * gap) return -1;
        for (int side : new int[] {-1, 1}) {
            int k = wing;
            while (k < border && (raw[cy * w + x + side * k] & 255) < 166) k++;
            if (k == border) return -1;
        }
        int radius = Math.round(.10f * gap), head = 0;
        for (int row = y; row <= cy; row++) {
            int at = row * w + x;
            for (int k = -radius; k <= radius; k++) {
                if ((raw[at + k] & 255) > 150 || (gray[at + k] & 255) > 145) return -1;
                if (labels[at + k] == OmrMeasurePostProcessor.NOTEHEAD) head++;
            }
        }
        if (head < .02f * gap * gap) return -1;
        int flank = Math.round(.62f * gap);
        for (int row = cy - Math.round(.95f * gap); row < cy - Math.round(.65f * gap); row++) {
            for (int k = -flank; k <= flank; k++)
                if ((raw[row * w + x + k] & 255) < 170) return -1;
        }
        // A single cap above a line is insufficient without a body below the crossing.
        int body = (last + Math.round(gap * .15f)) * w + x, thickness = 0;
        for (int k = -flank; k <= flank; k++)
            if ((raw[body + k] & 255) < 120 && (gray[body + k] & 255) < 120) thickness++;
        if (thickness < gap * .22f || thickness > gap * 1.05f) return -1;
        return connectedShaft(labels, gray, raw, w, x, cy, gap, Math.round(2.9f * gap), 0) ? cy : -1;
    }

    private static boolean connectedShaft(byte[] labels, byte[] gray, byte[] raw, int w, int x,
            int cy, float gap, int depth, int direction) {
        int flank = Math.round(.65f * gap);
        // Propagate connected source pixels. Unrelated staff segments must
        // not bridge a missing shaft merely by appearing on successive rows.
        long active = -1L;
        int stems = 0;
        for (int row = cy + Math.round(.5f * gap); row <= cy + depth; row++) {
            int at = row * w + x;
            long ink = 0, marked = 0, rail = 0;
            for (int k = -flank; k <= flank; k++) {
                if ((raw[at + k] & 255) > 190 || (gray[at + k] & 255) > 165) continue;
                if (labels[at + k] == OmrMeasurePostProcessor.NOTEHEAD) return false;
                long bit = 1L << (k + flank);
                ink |= bit;
                if ((raw[at + k] & 255) < 135 && (gray[at + k] & 255) < 145) rail |= bit;
                if (labels[at + k] == OmrMeasurePostProcessor.STEM_OR_REST) marked |= bit;
            }
            active = ink & (active | (active << 1) | (active >>> 1));
            if (active == 0) return false;
            if ((active & marked) != 0) stems++;
            if (direction != 0 && row >= cy + 2.6f * gap) {
                // A near-horizontal rail runs along a row before the next row.
                long previous;
                do {
                    previous = active;
                    active |= rail & ((previous << 1) | (previous >>> 1));
                } while (previous != active);
            }
        }
        return stems >= gap && (direction == 0 || (active & (1L << (flank + flank * direction))) != 0);
    }

    /** Require one continuous beam on one side and a clear opposite side.
     * Leave complex rhythms to normal decoding. */
    static boolean singleRail(byte[] labels, byte[] gray, byte[] raw, int w, int x, int y, float gap) {
        if (labels == null || raw == null || gray == null || labels.length != raw.length
                || gray.length != raw.length || !(gap >= 9 && gap <= 36) || w <= 0
                || x < 2 * gap || x + 2 * gap >= w || y < 0 || y + 5 * gap >= raw.length / w)
            return false;
        int sides = 0;
        for (int side = -1; side <= 1; side += 2) {
            int near = Math.round(.65f * gap), far = Math.round(1.15f * gap);
            int seen = 0, previous = -1;
            for (int dx = near; dx <= far; dx++) {
                int first = -1, last = -1, marks = 0, fringe = -1;
                for (int dy = Math.round(1.6f * gap); dy <= Math.round(4.9f * gap); dy++) {
                    int at = (y + dy) * w + x + side * dx;
                    if ((raw[at] & 255) >= 135) {
                        if ((raw[at] & 255) < 165 && labels[at] == OmrMeasurePostProcessor.SYMBOL) {
                            if (last >= 0 && dy > last + 2) return false;
                            if (fringe < 0) fringe = dy;
                        }
                        continue;
                    }
                    if ((gray[at] & 255) > 145) return false;
                    if (first < 0) {
                        if (fringe >= 0 && dy > fringe + 2) return false;
                        first = dy;
                    } else if (dy != last + 1) return false;
                    last = dy;
                    if (labels[at] == OmrMeasurePostProcessor.SYMBOL) marks++;
                }
                if (first < 0) {
                    if (fringe >= 0) return false;
                    continue;
                }
                int depth = last - first + 1;
                if (depth < gap * .24f || depth > gap * .85f || marks < depth * .5f
                        || first < 2.6f * gap || last > 4.6f * gap
                        || previous > 0 && Math.abs(first - previous) > .24f * gap) return false;
                if (dx == near && !connectedShaft(
                        labels, gray, raw, w, x, y, gap, (first + last) / 2, side)) return false;
                previous = first;
                seen++;
            }
            if (seen == 0) continue;
            if (seen != far - near + 1) return false;
            sides++;
        }
        return sides == 1;
    }
}
