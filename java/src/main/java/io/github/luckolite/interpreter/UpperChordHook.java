// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.RasterEvidence.grayInk;

final class UpperChordHook {
    private UpperChordHook() {}

    static boolean upperChordHook(byte[] ink, int w, int h, float ax, float ay, float lowX, float lowY,
            float bx, float gap) {
        if (gap < 9 || gap > 24 || ax < gap || bx + gap >= w || ay < 4 * gap || lowY + 1 >= h
                || bx-ax < 2.8f*gap || bx-ax > 4.5f*gap || lowY-ay < 2*gap
                || Math.abs(lowX-ax) > .14f*(lowY-ay)) return false;
        int threshold = BeamInkThreshold.at(ink, w, h, Math.round((ax+bx)*.5f),
                Math.round(ay-3.2f*gap), Math.round(ay), gap) - 20;
        int hits = 0, pad = Math.round(.18f*gap);
        for (int y = Math.round(ay); y <= lowY; y++) {
            int x = Math.round(ax + .51f*gap + (lowX-ax)*(y-ay)/(lowY-ay));
            if (grayInk(ink, w, x-pad, x+pad, y, y, threshold) > 0) hits++;
        }
        if (hits < .86f*(lowY-ay)) return false;
        int left = Math.round(ax+.88f*gap), right = Math.round(bx);
        int shortLeft = Math.round(bx-.20f*gap), control = Math.round(bx-.95f*gap);
        int rail = 0, hook = 0;
        boolean white = false;
        for (int y = Math.round(ay-3.35f*gap); y <= ay-1.35f*gap; y++) {
            if (grayInk(ink, w, left, right, y, y, threshold) >= .86f*(right-left+1)) {
                if (white) break;
                rail++;
            } else if (rail >= gap*.38f) {
                int dark = grayInk(ink, w, shortLeft, right, y, y, threshold);
                if (dark <= .34f*(right-shortLeft+1)) white = true;
                if (white && dark >= .8f*(right-shortLeft+1)
                        && grayInk(ink, w, left, control, y, y, threshold) <= .12f*(control-left+1)) hook++;
            }
        }
        return rail <= gap*.85f && hook >= gap*.24f;
    }
}
