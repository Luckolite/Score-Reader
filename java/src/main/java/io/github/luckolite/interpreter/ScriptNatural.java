// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Staggered shafts joined by two slanting bars, not an extra beamed attack. */
final class ScriptNatural {
    static boolean printed(byte[] ink, int w, int h, float cx, float cy, float g) {
        if (ink == null || ink.length != (long) w * h || !(g >= 10 && g <= 32
                && cx > 2*g && cx + 2*g < w && cy > 4*g && cy + 2*g < h)) return false;
        int x = Math.round(cx), y = Math.round(cy);
        int left = shaft(ink, w, x, y, g, -.55f, -.12f, -2.25f, -1.14f);
        int right = shaft(ink, w, x, y, g, .14f, .62f, -.32f, .82f);
        if (left < 0 || right - left < .46f * g || right - left > 1.02f * g) return false;
        int n = 0;
        for (int row = y - Math.round(.83f*g); row < y - .36f*g; row++)
            if ((ink[row*w + (left+right)/2] & 255) > 165) n++;
        return n > .12f*g && bar(ink,w,left,right,y,g) && bar(ink,w,left,right,y-Math.round(1.1f*g),g);
    }

    private static int shaft(byte[] ink, int w, int x, int y, float g, float a, float b, float c, float d) {
        int start = y + Math.round(c*g), end = y + Math.round(d*g);
        int best = -1, max = 0;
        for (int col = x + Math.round(a*g); col <= x + Math.round(b*g); col++) {
            int n = 0;
            for (int row = start; row <= end; row++) {
                int i = row*w + col;
                if ((ink[i]&255) < 185 || (ink[i+1]&255) < 185) n++;
            }
            if (n > max) { max = n; best = col; }
        }
        return max >= .86f * (end - start + 1) ? best : -1;
    }

    private static boolean bar(byte[] ink, int w, int left, int right, int y, float g) {
        int solid = 0;
        for (int row = y-Math.round(.36f*g); row <= y+.25f*g; row++) {
            int count = 0;
            for (int x = left; x <= right; x++)
                if ((ink[(row-Math.round(.55f*(x-left)))*w+x]&255)<185) count++;
            if (count >= .78f * (right-left+1)) solid++;
        }
        return solid >= .13f*g;
    }
}
