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

    // In a long handwritten natural the left shaft may end above the lower bar.
    // Check both separated crossbars, the hollow center and the staggered tails.
    static boolean longNatural(byte[] ink, int w, int h, float x, float y, float gap) {
        if (ink == null || ink.length != (long) w * h || !(gap >= 10 && gap <= 36
                && x > 3 * gap && x + gap < w && y > 2.2f * gap && y + 2.2f * gap < h)) return false;
        for (int cx = Math.round(x - 1.8f * gap); cx <= x - 1.06f * gap; cx++) {
            int cy = Math.round(y);
            int left = shaft(ink, w, cx, cy, gap, -.43f, -.16f, -1.45f, -.82f);
            int right = shaft(ink, w, cx, cy, gap, .05f, .34f, 1.03f, 1.79f);
            if (left < 0 || right < 0 || right - left < .18f * gap || right - left > .64f * gap) continue;
            int open = 0, stroke = 0;
            for (int j = cy - Math.round(.19f * gap); j <= cy + .36f * gap; j++) {
                int i = j * w + cx;
                if ((ink[i] & 255) > 175) open++;
                for (int k = right; k <= right + .3f * gap; k++) {
                    if ((ink[j * w + k] & 255) < 170) { stroke++; break; }
                }
            }
            if (open < .36f * gap || stroke < .43f * gap) continue;
            int l = cx - Math.round(.3f * gap), r = cx + Math.round(.3f * gap);
            if (bar(ink, w, l, r, cy - Math.round(.32f * gap), gap)
                    && bar(ink, w, l, r, cy + Math.round(.94f * gap), gap)) return true;
        }
        return false;
    }

}
