// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Connected writing at the upper rule and the opposing ends of a square quarter rest. */
final class ScriptTerminalInk {
    static boolean lettering(byte[] ink, int w, int h, float x, float y, float g) {
        if (ink == null || ink.length != (long) w * h || !(g >= 11 && g <= 30 && x > 3 * g
                && x + 4 * g < w && y > 3 * g && y + 2 * g < h)) return false;
        int left = 0, right = 0, space = 0, counter = 0;
        for (int dy = Math.round(.7f*g); dy <= 1.96f*g; dy++) {
            int start = (Math.round(y)-dy)*w;
            if (dark(ink, start, x+dy-2.32f*g, .31f*g) >= .1f*g) left++;
            if (dark(ink, start, x+dy+1.1f*g, .32f*g) >= 1) right++;
            if (dark(ink, start, x+.55f*g, .41f*g) == 0) space++;
        }
        for (int dy = -Math.round(.31f*g); dy <= .18f*g; dy++) {
            int start = (Math.round(y)+dy)*w;
            if (dark(ink,start,x+.43f*g,.08f*g) == 0 && dark(ink,start,x,.35f*g) >= .15f*g
                    && dark(ink,start,x+.82f*g,.32f*g) >= .12f*g) counter++;
        }
        return left >= .78f*g && right >= .89f*g && space >= .78f*g && counter >= .16f*g;
    }

    static boolean squareRest(byte[] ink, int w, int h, float x, float y, float g) {
        if (ink == null || ink.length != (long) w * h || !(g >= 11 && g <= 30 && x > 2*g
                && x + 2*g < w && y > 2*g && y + 2*g < h)) return false;
        int wing = 0, foot = 0;
        for (int dy = -Math.round(1.25f*g); dy < g*.55f; dy++) {
            int start = (Math.round(y)+dy)*w;
            if (dy < -.64f*g && dark(ink, start, x+.72f*g,.54f*g) > .69f*g
                    && dark(ink, start, x-.5f*g,.38f*g) == 0) wing++;
            if (dy > -.16f*g && dark(ink, start, x-.17f*g,.63f*g) > .96f*g
                    && dark(ink,start,x+.97f*g,.29f*g) == 0) foot++;
        }
        return wing >= .25f*g && foot >= .32f*g;
    }

    private static int dark(byte[] a, int row, float x, float radius) {
        int n = 0;
        for (int i = Math.round(x-radius); i <= x+radius; i++) if ((a[row+i]&255)<165) n++;
        return n;
    }
}
