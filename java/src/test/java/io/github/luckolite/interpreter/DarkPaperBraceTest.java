// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class DarkPaperBraceTest {
    private static final int WIDTH = 200, HEIGHT = 290, TOP = 40, BOTTOM = 244, GAP = 16, RULE = 120;

    @Test
    public void restoresTheSamePrintedBraceOnDarkPaper() {
        byte[] prepared = raster(255, 0, true);
        byte[] original = raster(100, 12, true);
        assertTrue(proved(original, prepared));
        assertFalse(proved(original, original));
    }

    @Test
    public void aPreparedBraceCannotSubstituteForAnAbsentOrWashedOutSourceContour() {
        byte[] prepared = raster(255, 0, true);
        assertFalse(proved(raster(100, 12, false), prepared));
        assertFalse(proved(raster(104, 89, true), prepared));
        assertFalse(proved(raster(100, 12, true), raster(255, 0, false)));
    }

    private static boolean proved(byte[] original, byte[] prepared) {
        return MixedStaffBrace.registeredBraceAt(original, prepared,
                WIDTH, HEIGHT, RULE + GAP, TOP, BOTTOM, GAP, 0);
    }

    private static byte[] raster(int paper, int ink, boolean brace) {
        byte[] pixels = new byte[WIDTH * HEIGHT];
        Arrays.fill(pixels, (byte) paper);
        float[] phases = {0, .18f, .27f, .39f, .5f, .61f, .73f, .82f, 1};
        int[] shape = {95, 91, 87, 102, 83, 102, 87, 91, 95};
        int segment = 0;
        for (int y = TOP; y <= BOTTOM; y++) {
            Arrays.fill(pixels, y * WIDTH + RULE - 4, y * WIDTH + RULE + 4, (byte) ink);
            if (!brace) continue;
            float phase = (y - TOP) / (float) (BOTTOM - TOP);
            while (phase > phases[segment + 1]) segment++;
            float fraction = (phase - phases[segment]) / (phases[segment + 1] - phases[segment]);
            int x = Math.round(shape[segment] + (shape[segment + 1] - shape[segment]) * fraction);
            Arrays.fill(pixels, y * WIDTH + x - 4, y * WIDTH + x + 4, (byte) ink);
        }
        return pixels;
    }
}
