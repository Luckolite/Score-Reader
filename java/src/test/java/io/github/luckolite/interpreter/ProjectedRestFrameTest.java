// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ProjectedRestFrameTest {
    private static final int W = 268, H = 212, X = 132, B = 140, G = 14;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H];

    private void draw(float slope, boolean rules, boolean turn) {
        Arrays.fill(gray, (byte) 245);
        Arrays.fill(labels, (byte) 0);
        for (int x = 0; x < W; x++) {
            int bottom = B + Math.round((x - X) * slope);
            if (rules) for (int line = 0; line < 5; line++) {
                int at = (bottom - line * G) * W + x;
                gray[at] = gray[at + W] = 76;
                labels[at] = labels[at + W] = OmrMeasurePostProcessor.STAFF;
            }
            if (!turn) continue;
            double u = (x - X) / (double) G;
            for (int i = -24; i <= 22; i++) {
                double v = i / (double) G;
                double center = v < -.84 ? -.15 + .5 * (v + 1.68)
                        : v < -.27 ? .28 - .78 * (v + .84)
                        : v < .46 ? -.17 + .6 * (v + .27) : -.39;
                double radius = v < -1.2 ? .14 : v < .4 ? .22 : .17;
                if (Math.abs(u - center) <= radius || v > .42 && v < .73 && u >= -.62 && u <= .3) {
                    int at = (bottom - 2 * G + i) * W + x;
                    gray[at] = 25;
                    labels[at] = OmrMeasurePostProcessor.SYMBOL;
                }
            }
        }
    }

    private float[] prove(byte[] raw, float slope, float floor) {
        return FloatingTremoloPairs.projectedQuarterFrame(labels, gray, raw, W, H, X, floor, G, slope);
    }

    @Test public void followsBothTiltDirectionsWithSmallPhaseErrors() {
        for (float slope : new float[]{.25f, -.25f}) {
            draw(slope, true, true);
            var fit = prove(gray.clone(), slope, B + 1);
            assertNotNull(fit);
            assertEquals(B - 2 * G, fit[0], 1.5f);
            assertEquals(G, fit[1], .7f);
        }
    }

    @Test public void rejectMissingInkOrUnregisteredRules() {
        draw(.25f, true, false);
        assertNull(prove(gray.clone(), .25f, B));
        var absent = gray.clone();
        draw(.25f, true, true);
        assertNull(prove(absent, .25f, B));
        assertNull(prove(gray, .25f, B));
        assertNull(prove(gray.clone(), .25f, B + 3 * G));
        assertNull(prove(gray.clone(), 0, B));
        draw(.25f, false, true);
        assertNull(prove(gray.clone(), .25f, B));
    }
}
