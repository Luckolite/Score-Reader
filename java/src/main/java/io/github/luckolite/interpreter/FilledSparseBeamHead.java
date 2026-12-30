// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A sparse oval's filled interior is independent of an adjacent printed rail. */
final class FilledSparseBeamHead {
    static boolean matches(byte[] gray, int w, int h, float x, float y, float gap) {
        if (gray == null
                || w < 1
                || h < 1
                || gray.length != (long) w * h
                || !Float.isFinite(x + y + gap)
                || gap < 8) return false;
        float rx = gap * .69f, ry = gap * .4f;
        int reach = (int) Math.ceil(gap);
        if (x - reach < 0 || x + reach >= w || y - reach < 0 || y + reach >= h) return false;
        int total = 0, dark = 0;
        int support = coreReach(gap, reach);
        for (int dy = -support; dy <= support; dy++)
            for (int dx = -support; dx <= support; dx++) {
                if (dx * dx / (rx * rx) + (dy + .4f * dx) * (dy + .4f * dx) / (ry * ry) > .45f)
                    continue;
                int ink = gray[Math.round(y + dy) * w + Math.round(x + dx)] & 255;
                total++;
                if (ink >= 225) return false;
                if (ink < 205) dark++;
            }
        return total >= Math.ceil(gap * gap * .18f) && dark >= total * .8f;
    }

    static boolean completeInterior(
            byte[] gray, int w, int h, SymbolStemHeadRecovery.Head head, float gap) {
        if (gray == null
                || head == null
                || w < 1
                || h < 1
                || gray.length != (long) w * h
                || !Float.isFinite(gap + head.x() + head.y())
                || gap < 8
                || gap > Math.min(w, h) / 8f
                || head.left() < 0
                || head.right() >= w
                || head.top() < 0
                || head.bottom() >= h
                || head.left() > head.right()
                || head.top() > head.bottom()) return false;
        int radius = Math.max(1, Math.round(gap * .15f));
        for (int dy = -radius; dy <= radius; dy++)
            for (int dx = -radius; dx <= radius; dx++) {
                float x = head.x() + dx, y = head.y() + dy;
                if (x < head.left() || x > head.right() || y < head.top() || y > head.bottom())
                    continue;
                if (completeInterior(gray, w, h, x, y, gap)) return true;
            }
        return false;
    }

    /** Three independently complete inner sectors tolerate one broken rim attachment.
     * A rail or curved hook cannot establish the missing interior sectors. */
    static boolean completeInterior(byte[] gray, int w, int h, float x, float y, float gap) {
        if (gray == null
                || w < 1
                || h < 1
                || gray.length != (long) w * h
                || !Float.isFinite(x + y + gap)
                || gap < 8) return false;
        float rx = gap * .69f, ry = gap * .4f;
        int reach = (int) Math.ceil(gap);
        if (x - reach < 0 || x + reach >= w || y - reach < 0 || y + reach >= h) return false;
        int[] total = new int[4], filled = new int[4];
        int samples = 0;
        int support = coreReach(gap, reach);
        for (int dy = -support; dy <= support; dy++)
            for (int dx = -support; dx <= support; dx++) {
                float tilted = dy + .4f * dx;
                if (dx * dx / (rx * rx) + tilted * tilted / (ry * ry) > .45f) continue;
                int sector = (tilted >= 0 ? 2 : 0) + (dx >= 0 ? 1 : 0);
                total[sector]++;
                samples++;
                if ((gray[Math.round(y + dy) * w + Math.round(x + dx)] & 255) < 225)
                    filled[sector]++;
            }
        int complete = 0;
        for (int q = 0; q < 4; q++) if (total[q] > 0 && filled[q] == total[q]) complete++;
        return samples >= Math.ceil(gap * gap * .18f) && complete >= 3;
    }

    // Inside the ellipse, |dx| <= sqrt(.45) * .69 * gap and
    // |dy| <= sqrt(.45) * (.4 + .4 * .69) * gap. Half a gap
    // conservatively encloses both rounded pixel-coordinate bounds.
    private static int coreReach(float gap, int reach) {
        return gap <= 1024 ? (int) Math.ceil(gap * .5f) : reach;
    }

    /** A blurred staff may carry SYMBOL labels across both tips. Check the local
     * ruling on either side before reclassifying two already detected heads. */
    static boolean continuingRule(byte[] gray, int w, int h, int[] a, int[] b, float gap) {
        if (a[0] > b[0]) return continuingRule(gray, w, h, b, a, gap);
        int reach = Math.round(1.2f * gap), inset = Math.round(.55f * gap);
        if (a[0] < reach || b[0] + reach >= w || b[0] - a[0] < 2 * inset + 1) return false;
        float slope = (b[1] - a[1]) / (float) (b[0] - a[0]);
        float left = ruleWeight(gray, w, h, a, slope, gap, a[0] - reach, a[0] - inset);
        if (left == 0) return false;
        float right = ruleWeight(gray, w, h, a, slope, gap, b[0] + inset, b[0] + reach);
        if (right == 0) return false;
        float middle = ruleWeight(gray, w, h, a, slope, gap, a[0] + inset, b[0] - inset);
        return middle > 0 && Math.max(Math.abs(left - middle), Math.abs(right - middle)) <= .07f * gap;
    }

    private static float ruleWeight(byte[] gray, int w, int h, int[] a, float slope,
            float gap, int start, int end) {
        int count = 0, total = 0, radius = Math.round(gap * 2);
        for (int x = start; x <= end; x++) {
            int y = Math.round(a[1] + slope * (x - a[0]));
            if (y < radius || y + radius >= h) return 0;
            int prev = 0, mid = 0;
            float last = 0;
            for (int k = -radius; k < radius; k++) {
                if ((gray[(y + k) * w + x] & 255) >= 165) continue;
                int top = k;
                while (k < radius && (gray[(y + k) * w + x] & 255) < 165) k++;
                int size = k - top;
                if (size < 2) continue;
                float center = (top + k - 1) * .5f;
                boolean matches = prev >= 2 && Math.max(size, prev) <= .42f * gap
                        && Math.abs(size - prev) <= .15f * gap
                        && Math.abs(center - last - gap) <= .2f * gap;
                if (mid != 0) {
                    if (matches) {
                        count++;
                        total += mid;
                    }
                    break;
                }
                if (matches && Math.abs(center) <= .45f * gap) mid = size;
                prev = size;
                last = center;
            }
        }
        return count * 4 >= 3 * (end - start + 1) ? (float) total / count : 0;
    }

    static boolean rootedEnds(
            byte[] labels, byte[] gray, int w, int h, int[] a, int[] b, float gap) {
        if (labels == null
                || gray == null
                || labels.length != gray.length
                || gray.length != (long) w * h
                || a == null
                || b == null
                || a.length != 3
                || b.length != 3
                || !Float.isFinite(gap)
                || gap < 8
                || Math.abs(a[2]) != 1
                || a[2] != b[2]
                || a[0] == b[0]) return false;
        return PrintedSingleBeamPath.connects(gray, w, h, a, b, gap, labels)
                && cap(labels, gray, w, h, a, Integer.signum(b[0] - a[0]), gap)
                && cap(labels, gray, w, h, b, Integer.signum(a[0] - b[0]), gap);
    }

    private static boolean cap(
            byte[] labels, byte[] gray, int w, int h, int[] stem, int side, float gap) {
        int near = Math.max(2, (int) Math.ceil(gap * .2f)),
                far = Math.max(near + 1, (int) Math.ceil(gap * .45f));
        for (int d = near; d <= far; d++) {
            int x = stem[0] + side * d;
            if (x < 0 || x >= w || !PrintedSingleBeamPath.capColumn(
                    labels, gray, w, h, x, stem, gap, 0, h - 1)) return false;
        }
        return true;
    }
}
