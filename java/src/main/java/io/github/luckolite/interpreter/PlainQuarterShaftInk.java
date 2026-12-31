// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Separates a bare shaft from branches that extend beyond both staff-rule flanks. */
final class PlainQuarterShaftInk {
    private PlainQuarterShaftInk() {}

    static boolean clear(byte[] labels, byte[] gray, int width, int height,
            int x, int tip, int direction, float gap) {
        return clear(labels, gray, width, height, x, tip, direction, gap, 0);
    }

    /** Only the outside paper sample moves past the independently proved divider. */
    static boolean clearBesideLeftDivider(byte[] labels, byte[] gray, int width, int height,
            int x, int tip, int direction, float gap) {
        return clear(labels, gray, width, height, x, tip, direction, gap, Math.round(gap * .5f));
    }

    private static boolean clear(byte[] labels, byte[] gray, int width, int height,
            int x, int tip, int direction, float gap, int leftFlankShift) {
        int wingNear = Math.round(gap * .48f), wingFar = Math.round(gap * 1.31f);
        int flankNear = Math.round(gap * 1.58f), flankFar = Math.round(gap * 2.05f);
        int beyond = Math.round(gap * .14f), within = Math.round(gap * 2.1f);
        int start = Math.min(tip + direction * beyond, tip - direction * within);
        int end = Math.max(tip + direction * beyond, tip - direction * within);
        if (x - flankFar - leftFlankShift < 0 || x + flankFar >= width || start < 0 || end >= height) return false;
        int minimumRun = Math.max(3, (int) Math.ceil(gap * .24f));
        int streak = 0, exposed = 0, rule = 0;
        for (int y = start; y <= end; y++) {
            int row = y * width;
            int left = mean(gray, row + x - flankFar - leftFlankShift, row + x - flankNear - leftFlankShift);
            int right = mean(gray, row + x + flankNear, row + x + flankFar);
            // Refuse a dark branch against the darker exposed paper flank.
            int limit = Math.min(181, Math.min(left, right) - 24);
            boolean branch = hasRun(gray, row + x - wingFar, row + x - wingNear, limit, minimumRun)
                    || hasRun(gray, row + x + wingNear, row + x + wingFar, limit, minimumRun)
                    || hasBeamMask(labels, row + x - wingFar, row + x - wingNear, minimumRun + 1)
                    || hasBeamMask(labels, row + x + wingNear, row + x + wingFar, minimumRun + 1);
            streak = branch ? streak + 1 : 0;
            if (streak >= 2) return false;
            if (!branch && Math.min(left, right) >= 187) exposed++;
            if (!branch && Math.max(left, right) <= 177) rule++;
        }
        return exposed >= gap * .7f && rule >= 2;
    }

    static boolean slurBelowTip(byte[] labels, byte[] gray, int width, int height,
            int x, int tip, float headY, float gap) {
        int near = Math.round(gap * .24f), far = (int) Math.floor(gap * .75f);
        int top = tip - Math.round(gap * .16f), bottom = tip + Math.round(gap * 1.40f);
        int bowTop = Math.round(headY - gap * .98f), bowBottom = Math.round(headY - gap * .52f);
        if (x - far < 0 || x + far >= width || top < 0 || bowBottom >= height
                || bowTop <= bottom || bowBottom < bowTop) return false;
        for (int y = top; y <= bottom; y++) {
            int row = y * width;
            for (int dx = near; dx <= far; dx++)
                if ((gray[row + x - dx] & 255) < 200 || (gray[row + x + dx] & 255) < 200
                        || labels[row + x - dx] == OmrMeasurePostProcessor.SYMBOL
                        || labels[row + x + dx] == OmrMeasurePostProcessor.SYMBOL) return false;
        }
        int narrowColumns = 0, maximumThickness = Math.round(gap * .32f);
        for (int dx = near; dx <= far; dx++) {
            int dark = 0;
            for (int y = bowTop; y <= bowBottom; y++)
                if ((gray[y * width + x + dx] & 255) < 190) dark++;
            if (dark >= 2 && dark <= maximumThickness) narrowColumns++;
        }
        return narrowColumns >= (far - near + 1) * .8f;
    }

    private static boolean hasRun(byte[] gray, int first, int last, int limit, int minimum) {
        int run = 0;
        for (int at = first; at <= last; at++) {
            run = (gray[at] & 255) < limit ? run + 1 : 0;
            if (run == minimum) return true;
        }
        return false;
    }

    private static boolean hasBeamMask(byte[] labels, int first, int last, int minimum) {
        int run = 0;
        for (int at = first; at <= last; at++) {
            run = labels[at] == OmrMeasurePostProcessor.SYMBOL ? run + 1 : 0;
            if (run == minimum) return true;
        }
        return false;
    }

    private static int mean(byte[] gray, int first, int last) {
        int sum = 0;
        for (int at = first; at <= last; at++) sum += gray[at] & 255;
        return sum / (last - first + 1);
    }

    /** A high downstem can cross several short ledgers and the first two staff rules.
     * A competing single tremolo may be dismissed only on that second rule. */
    static boolean bareLedger(byte[] gray, byte[] raw, int w, int h, float x, float y, float g, int strokeY) {
        if (gray == null || raw == null || raw == gray || g < 10 || g > 24
                || gray.length != (long) w * h || raw.length != gray.length || !Float.isFinite(x + y + g)
                || x < 4 * g || x + 4 * g >= w || y < g || y + 9 * g >= h) return false;
        for (int ledger = 2; ledger <= 3; ledger++) {
            float hint = y + (4 + ledger) * g;
            var a = PrintedDirectionStaff.printedRules(gray, w, h, x, hint, g);
            if (a == null || Math.abs(a[0] - y - (4 + ledger) * a[1]) > .32f * g) continue;
            var b = PrintedDirectionStaff.printedRules(raw, w, h, x, hint, g);
            if (b == null || Math.abs(a[0] - b[0]) > .15f * g || Math.abs(a[1] - b[1]) > .08f * g)
                continue;
            if (strokeY >= 0 && (Math.abs(strokeY - a[0] + 3 * a[1]) > .18f * g
                    || Math.abs(strokeY - b[0] + 3 * b[1]) > .18f * g)) continue;
            int left = Math.round(x - .85f * g), right = Math.round(x - .37f * g);
            for (int stem = left; stem <= right; stem++)
                if (ledgerShaft(gray, w, stem, y, a[0], a[1], ledger)
                        && ledgerShaft(raw, w, stem, y, b[0], b[1], ledger)) return true;
        }
        return false;
    }

    private static boolean ledgerShaft(byte[] p, int w, int stem, float y, float floor, float g, int ledger) {
        int second = Math.round(floor - 3 * g);
        int from = Math.round(y + .55f * g);
        int end = second + Math.round(.8f * g);
        int lo = 255, hi = 0;
        for (int row = from; row <= end; row++) {
            int off = row * w + stem;
            int v = p[off] & 255;
            lo = Math.min(lo, v);
            hi = Math.max(hi, p[off - Math.round(g)] & 255);
        }
        if (hi - lo < 65) return false;
        int cut = lo + (hi - lo) * 3 / 5;
        int last = from;
        while (last < end && (p[last * w + stem] & 255) < cut) last++;
        if (last < second + g * .18f || last >= end) return false;
        int near = Math.round(.42f * g), far = Math.round(1.14f * g);
        for (int k = 1; k < ledger; k++) {
            int center = Math.round(y + k * g);
            if ((p[center * w + stem - Math.round(g)] & 255) < cut) return false;
            if ((p[center * w + stem + near] & 255) >= cut
                    && (p[(center + 1) * w + stem + near] & 255) >= cut
                    && (p[(center - 1) * w + stem + near] & 255) >= cut) return false;
        }
        // A beam can hide on a staff line. Require thin rules on both sides
        // and compare the ink beside the shaft to the exposed outer rules.
        for (int i = 3; i <= 4; i++) {
            int line = Math.round(floor - i * g);
            for (int side = -1; side <= 1; side += 2) {
                int next = 0, farSide = 0;
                for (int d = 0; d < 3; d++) {
                    int wing = stem + side * Math.round(g * (.52f + .17f * d));
                    int flank = stem + side * Math.round(g * (1.54f + .17f * d));
                    for (int row = line - Math.round(g * .46f); row <= line + Math.round(g * .46f); row++) {
                        if ((p[row * w + wing] & 255) < cut) next++;
                        if ((p[row * w + flank] & 255) < cut) farSide++;
                    }
                }
                if (farSide < g * .25f || next < g * .25f || next > g * 1.28f || next > farSide + .39f * g)
                    return false;
            }
        }
        int run = 0;
        int stop = Math.round(floor - 4 * g);
        for (int row = Math.round(y + 1.42f * g); row <= last; row++) {
            int off = row * w + stem;
            float d = row < stop - .5f * g ? row - y : row - floor;
            if (Math.abs(Math.round(d / g) * g - d) < .31f * g) {
                run = 0;
                continue;
            }
            if (hasRun(p, off - far, off - near, cut, 3) || hasRun(p, off + near, off + far, cut, 3))
                run++;
            else run = 0;
            if (run >= 2) return false;
        }
        return true;
    }
    // A stem leaning across ledger lines can end at different rules in the
    // two thresholded images. Trace each open space instead of a fixed column.
    static boolean ledgerStem(byte[] ink, int w, int h, float x, float y, float g, int depth) {
        if (ink == null || ink.length != (long)w*h || !(g>=10 && g<=24)
                || !(depth==2 || depth==3) || !(x>=3*g && x+2*g<w && y>=g && y+6*g<h)) return false;
        int start=Math.round(y+.74f*g), end=Math.round(y+(depth+2.6f)*g);
        int cx=Math.round(x), stem=-1, first=-1, checked=0;
        for (int row=start;row<=end;row++) {
            float phase=(row-y)/g;
            int line=Math.round(phase);
            if (Math.abs(phase-line)<.30f) continue;
            int p=row*w, lo=w, hi=-1;
            for (int col=Math.round(x-1.55f*g);col<=Math.round(x+.56f*g);col++) {
                if ((ink[p+col]&255)>=140) continue;
                lo=Math.min(lo,col);
                hi=col;
            }
            if (phase>depth+2) {
                if (hi>=0) return false;
                continue;
            }
            if (hi<0 || hi-lo+1>.52f*g) return false;
            int mid=(lo+hi)/2;
            if (mid>x-.23f*g || mid<x-1.24f*g || stem>=0 && Math.abs(mid-stem)>.3f*g) return false;
            if (first<0) first=mid;
            stem=mid;
            checked++;
        }
        if (checked<g || Math.abs(first-stem)>.55f*g) return false;
        for (int k=1;k<depth;k++) {
            int support=0;
            for (int row=Math.round(y+(k-.25f)*g);row<=Math.round(y+(k+.25f)*g);row++) {
                int p=row*w+cx;
                if ((ink[p-Math.round(1.8f*g)]&255)<140 || (ink[p+Math.round(1.45f*g)]&255)<140) continue;
                int dark=0;
                for (int dx=-Math.round(.6f*g);dx<=Math.round(.6f*g);dx++)
                    if ((ink[p+dx]&255)<140) dark++;
                if (dark>=g) support++;
            }
            if (support<2) return false;
        }
        // A beam can coincide with a staff line. Compare the exposed
        // thickness on both sides before accepting the bare stem.
        for (int k=depth;k<=depth+2;k++) {
            int left=0, right=0;
            for (int row=Math.round(y+(k-.38f)*g);row<Math.round(y+(k+.38f)*g);row++) {
                if ((ink[row*w+Math.round(x-1.45f*g)]&255)<140) left++;
                if ((ink[row*w+Math.round(x+.20f*g)]&255)<140) right++;
            }
            if (Math.min(left,right)==0 || Math.max(left,right)>.43f*g
                    || Math.abs(left-right)>.17f*g) return false;
        }
        return true;
    }

}
