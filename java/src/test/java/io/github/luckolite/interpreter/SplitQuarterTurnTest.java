// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class SplitQuarterTurnTest {
    private static final int W = 82, H = 105, X = 36, Y = 22;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H];

    private void draw(int gap, boolean flat, boolean tail) {
        Arrays.fill(labels, (byte) 0);
        Arrays.fill(gray, (byte) 232);
        for (int y = Y; y < Y + 3 * gap; y++) {
            double t = (double) (y - Y) / gap;
            double center = t < .75 ? -.22 + .55 * t : t < 1.33 ? .19 - .65 * (t - .75)
                    : t < 2 ? -.19 + .5 * (t - 1.33) : .11 - .4 * (t - 2);
            double radius = t < .45 ? .14 : t < 1.48 ? .29 : t < 2 ? .17 : t < 2.5 ? .48 : .12;
            for (int x = X - gap; x <= X + gap; x++) {
                double dx = (double) (x - X) / gap;
                boolean dark = flat ? Math.abs(dx + .25) <= .1 || t > 1.15 && t < 2 && Math.abs(dx) < .36
                        : Math.abs(dx - center) < radius && (tail || t < 2);
                if (!dark) continue;
                int p = y * W + x;
                gray[p] = 49;
                labels[p] = t < 2 ? OmrMeasurePostProcessor.CLEF_OR_KEY : OmrMeasurePostProcessor.SYMBOL;
            }
        }
    }

    private boolean matches(byte[] original, float gap) {
        return OmrScoreInterpreter.splitQuarterInk(labels, gray, original, W, H, X, Y, gap);
    }

    @Test public void twoIndependentTurnsAtMultipleScales() {
        for (int gap : new int[] {10, 14, 18}) {
            draw(gap, false, true);
            assertTrue("gap " + gap, matches(gray.clone(), gap));
            assertFalse(matches(gray, gap));
            assertFalse(matches(null, gap));
        }
    }

    @Test public void noPromotionOfAFlatOrClippedHook() {
        draw(14, true, true);
        assertFalse(matches(gray.clone(), 14));
        draw(14, false, false);
        assertFalse(matches(gray.clone(), 14));
        byte[] missing = gray.clone();
        draw(14, false, true);
        assertFalse(matches(missing, 14));
        var broken = gray.clone();
        Arrays.fill(broken, (Y + 14) * W, (Y + 15) * W, (byte) 243);
        assertFalse(matches(broken, 14));
        Arrays.fill(labels, OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertFalse(matches(gray.clone(), 14));
    }

    @Test public void competingHeadIsKept() {
        draw(14, false, true);
        labels[(Y + 14) * W + X] = OmrMeasurePostProcessor.NOTEHEAD;
        assertFalse(matches(gray.clone(), 14));
    }
}
