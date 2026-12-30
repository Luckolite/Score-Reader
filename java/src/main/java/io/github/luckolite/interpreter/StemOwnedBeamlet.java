// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A short straight beamlet rooted on a shaft and parallel to its continuing primary beam. */
final class StemOwnedBeamlet {
    private StemOwnedBeamlet() {}

    static boolean terminalPair(byte[] ink, byte[] source, int w, int h,
            ObservedStaffRuleFringe.Observation stem, float headX, float headY, float gap) {
        if (stem == null || !stem.valid || !stem.attached) return false;
        // At a downstem the outer band ends below the seam. Keep the
        // probe on the head's left edge, clear of short ledger strokes.
        if (!stem.upward && (stem.stemX > headX - .2f * gap || stem.stemX < headX - 1.15f * gap
                || stem.stemEnd - headY < 2.4f * gap || stem.stemEnd - headY > 5.5f * gap)) return false;
        return clippedPair(ink, source, w, h, stem.stemX, stem.stemEnd, gap);
    }

    // A slanted shaft may end at the inner rail in a vertical scan. Look back
    // along the printed group for two thick bands with a common lighter seam.
    static boolean clippedPair(byte[] ink, byte[] source, int w, int h, int x, int tip, float gap) {
        if (ink == null || source == null || ink == source || ink.length != (long) w * h
                || source.length != ink.length || !(gap >= 10 && gap <= 28)
                || x < 2 * gap || x + gap >= w || tip < 3 * gap || tip + 2 * gap >= h) return false;
        int step = Math.round(.59f * gap);
        int near = x - Math.round(.44f * gap);
        int last = 0, prior = 0;
        for (int i = 0; i < 3; i++) {
            int col = near - i * step;
            int seam = pairedSeam(ink, source, w, col, tip, gap);
            if (seam < 0 || i > 0 && Math.abs(seam - last) > .31f * gap
                    || i == 2 && Math.abs(seam - 2 * last + prior) > .21f * gap) return false;
            if (i == 0) {
                int outside = x + Math.round(.45f * gap);
                int dark = 0;
                for (int y = seam - Math.round(.69f * gap); y <= seam + Math.round(.69f * gap); y++) {
                    int at = y * w + outside;
                    if ((ink[at] & 255) < 110 || (source[at] & 255) < 90) dark++;
                }
                if (dark > .46f * gap) return false;
            }
            // Trace both bands continuously back to the attached stem.
            int span = i == 0 ? x - col - Math.round(.25f * gap) : step;
            int offset = Math.round(.4f * gap);
            for (int dx = 1; dx <= span; dx++) {
                int row = i == 0 ? seam : seam + Math.round((last - seam) * dx / (float) span);
                int u = (row - offset) * w + col + dx, v = (row + offset) * w + col + dx;
                if ((ink[u] & 255) >= 130 || (ink[v] & 255) >= 130
                        || (source[u] & 255) >= 105 || (source[v] & 255) >= 105) return false;
            }
            prior = last;
            last = seam;
        }
        return true;
    }

    private static int pairedSeam(byte[] a, byte[] b, int w, int x, int tip, float g) {
        int inner = Math.round(.22f * g), outer = Math.round(.56f * g);
        for (int y = tip - Math.round(1.32f * g); y <= tip + Math.round(.16f * g); y++) {
            int p = y * w + x;
            if ((a[p] & 255) < 45 || (b[p] & 255) < 30) continue;
            if (!clearBeyondRail(a, b, p, -w, g) || !clearBeyondRail(a, b, p, w, g)) continue;
            int hits = 0;
            for (int dy = inner; dy <= outer; dy++) {
                int u = p - dy * w, v = p + dy * w;
                if ((a[u] & 255) < 100 && (a[v] & 255) < 100 && (b[u] & 255) < 85 && (b[v] & 255) < 85
                        && (a[p] & 255) - Math.max(a[u] & 255, a[v] & 255) >= 36
                        && (b[p] & 255) - Math.max(b[u] & 255, b[v] & 255) >= 24) hits++;
            }
            if (hits >= .82f * (outer - inner + 1)) return y;
        }
        return -1;
    }

    private static boolean clearBeyondRail(byte[] a, byte[] b, int p, int stride, float gap) {
        for (int d = Math.round(.92f * gap); d <= Math.round(1.06f * gap); d++) {
            int at = p + d * stride;
            if ((a[at] & 255) >= 140 && (b[at] & 255) >= 102) return true;
        }
        return false;
    }

    static boolean proves(
            byte[] gray, int width, int height, int[] shaft, float gap) {
        if (gap < 8 || shaft == null) return false;
        int x = shaft[0], tip = shaft[1], direction = shaft[2];
        for (int side : new int[] {-1, 1}) {
            float[] first = bands(gray, width, height, x + side * Math.round(gap * .24f),
                    tip, direction, gap);
            float[] middle = bands(gray, width, height, x + side * Math.round(gap * .42f),
                    tip, direction, gap);
            float[] last = bands(gray, width, height, x + side * Math.round(gap * .58f),
                    tip, direction, gap);
            if (first.length != 2 || middle.length != 2 || last.length != 2) continue;
            float separation = first[1] - first[0];
            if (separation < gap * .56f || separation > gap * .95f
                    || Math.abs(last[1] - last[0] - separation) > gap * .13f
                    || Math.abs(middle[1] - middle[0] - separation) > gap * .13f
                    || Math.abs(last[0] - first[0]) > gap * .23f
                    || Math.abs(middle[0] - (first[0] + last[0]) * .5f) > gap * .10f)
                continue;
            float[] continuation = bands(gray, width, height,
                    x + side * Math.round(gap * 1.05f), tip, direction, gap);
            float[] opposite = bands(gray, width, height,
                    x - side * Math.round(gap * .58f), tip, direction, gap);
            if (continuation.length != 1
                    || Math.abs(continuation[0] - last[0]) > gap * .28f) continue;
            if (opposite.length == 0) {
                // At a group end the primary ends on this shaft too. Check for
                // clear paper beyond it and an uninterrupted rail into the group.
                if (!terminal(gray, width, height, x, tip, direction, side, gap,
                        first[0], continuation[0])) continue;
            } else if (opposite.length != 1 || Math.abs(opposite[0] - first[0]) > gap * .48f) {
                continue;
            }

            // The inside core must meet this shaft. Reject a white break or a neighboring flag.
            float root = first[1] - (last[1] - first[1]) * (.24f / .34f);
            int distance = Math.round(root);
            boolean attached = true;
            for (int dx = 0; dx <= Math.round(gap * .24f); dx++) {
                int sample = Math.round(root + (first[1] - root) * dx / (gap * .24f));
                if (!ink(gray, width, height, x + side * dx, tip - direction * sample)
                        || !ink(gray, width, height, x, tip - direction * distance--)) {
                    attached = false;
                    break;
                }
            }
            if (attached) return true;
        }
        return false;
    }

    private static boolean terminal(byte[] gray, int width, int height, int x, int tip,
            int direction, int side, float gap, float first, float continuation) {
        int end = Math.round(gap * 1.3f);
        float[] far = bands(gray, width, height, x + side * end, tip, direction, gap);
        if (far.length != 1 || Math.abs(far[0] - continuation) > gap * .16f) return false;
        for (int dx = 0; dx <= end; dx++) {
            float center = first + (far[0] - first) * (dx / gap - .24f) / 1.06f;
            if (!ink(gray, width, height, x + side * dx, tip - direction * Math.round(center)))
                return false;
            if (dx >= gap * .40f && dx <= gap * .72f
                    && ink(gray, width, height, x - side * dx, tip - direction * Math.round(first)))
                return false;
        }
        return true;
    }

    private static float[] bands(
            byte[] gray, int width, int height, int x, int tip, int direction, float gap) {
        int low = Math.round(-gap * .6f), high = Math.round(gap * 1.7f);
        int start = low;
        float[] centers = new float[2];
        int count = 0;
        for (int d = low; d <= high + 1; d++) {
            if (d <= high && ink(gray, width, height, x, tip - direction * d)) continue;
            int size = d - start;
            if (start != low && d <= high && size >= gap * .39f && size <= gap * .76f) {
                if (count == centers.length) return new float[0];
                centers[count++] = (start + d - 1) * .5f;
            }
            start = d + 1;
        }
        return java.util.Arrays.copyOf(centers, count);
    }

    private static boolean ink(byte[] gray, int w, int h, int x, int y) {
        return x >= 0 && x < w && y >= 0 && y < h && (gray[y * w + x] & 255) < 155;
    }

    // A primary rail over three shafts can have a short inward hook at
    // each end. The thin seam may stay below a fixed black/white cut.
    static boolean oppositeHooks(byte[] ink, int w, int h, int[] left, int[] middle, int[] right, float gap) {
        if (ink == null || ink.length != (long) w*h || !(gap >= 8 && gap <= 22)
                || left == null || middle == null || right == null
                || left[2] != -1 || middle[2] != -1 || right[2] != -1) return false;
        int x0 = left[0], x1 = right[0], y0 = left[1], y1 = right[1];
        if (x0 < gap || x1 + gap >= w || Math.min(y0,y1) < gap || Math.max(y0,y1)+2*gap >= h
                || middle[0]-x0 < 1.8f*gap || x1-middle[0] < 1.8f*gap || x1-x0 > 8*gap
                || Math.abs(y1-y0) > .12f*(x1-x0)) return false;
        float slope = (y1-y0)/(float)(x1-x0);
        if (Math.abs(middle[1]-y0-(middle[0]-x0)*slope) > .25f*gap) return false;
        for (int x = x0; x <= x1; x++) {
            int core = Math.round(y0 + slope*(x-x0) + .4f*gap);
            if ((ink[core*w+x]&255) > 105) return false;
        }
        return inwardHook(ink,w,x0,y0,1,gap) && inwardHook(ink,w,x1,y1,-1,gap);
    }

    private static boolean inwardHook(byte[] ink, int w, int x, int y, int side, float gap) {
        int core = Math.round(.4f*gap), inner = Math.round(1.12f*gap), base = Math.round(1.34f*gap);
        int paper = ink[(y+core)*w+x-side*Math.round(.55f*gap)] & 255;
        int extension = ink[(y+inner)*w+x+side*Math.round(1.16f*gap)] & 255;
        int clearance = Math.min(paper, extension);
        for (int dx = 0; dx <= Math.round(.45f*gap); dx++) {
            int p = y*w+x+side*dx;
            int dark = Math.max(ink[p+core*w]&255, Math.max(ink[p+inner*w]&255, ink[p+base*w]&255));
            if (dark > 105 || clearance-dark < 55) return false;
            if (dx < .24f*gap) continue;
            int seam = 0;
            for (int dy = Math.round(.7f*gap); dy <= gap; dy++)
                seam = Math.max(seam, ink[p+dy*w]&255);
            if (seam-dark < 42) return false;
        }
        return true;
    }
}
