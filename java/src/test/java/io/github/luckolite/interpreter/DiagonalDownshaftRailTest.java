// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class DiagonalDownshaftRailTest {
    private static final int GAP = 14;
    private static final int BOTTOM = 66;
    private static final int HEIGHT = 145;

    @Test
    public void bilateralBeamOwnsTheAngledDownshaftAcrossPixelPhases() {
        assertTrue(proves(0, 0, true, true, false));
        assertTrue(proves(1, 3, true, true, false));
        assertTrue(proves(2, 0, true, true, false));
    }

    @Test
    public void staffRuleAndSinglePlaneBeamLeaveRestOwnershipIntact() {
        assertFalse(proves(0, 0, false, false, false));
        assertFalse(proves(0, 0, true, false, false));
        assertFalse(proves(0, 0, false, true, false));
    }

    @Test
    public void detachedStrokeCannotBorrowTheBeam() {
        assertFalse(proves(0, 0, true, true, true));
    }

    private static boolean proves(int leftPad, int rightPad, boolean preparedBeam, boolean rawBeam,
            boolean brokenShaft) {
        int width = 165 + leftPad + rightPad, x = 75 + leftPad;
        byte[] prepared = draw(width, x, preparedBeam, brokenShaft);
        byte[] raw = draw(width, x, rawBeam, brokenShaft);
        return FadedUpStemNoteSupport.provesDiagonalDownshaftToRail(prepared, raw, width, HEIGHT,
                x - 6, BOTTOM - 11, x + 6, BOTTOM, GAP);
    }

    private static byte[] draw(int width, int x, boolean beam, boolean brokenShaft) {
        byte[] raster = new byte[width * HEIGHT];
        Arrays.fill(raster, (byte) 251);
        for (int y = BOTTOM - 11; y <= BOTTOM; y++) {
            for (int dx = -6; dx <= 6; dx++) {
                if (dx * dx / 36.0 + Math.pow((y - BOTTOM + 5.5) / 5.7, 2) <= 1)
                    raster[y * width + x + dx] = 28;
            }
        }
        for (int dy = -2; dy <= 21; dy++) {
            if (brokenShaft && dy >= 3 && dy <= 7) continue;
            int root = x + Math.round(dy * .25f);
            Arrays.fill(raster, (BOTTOM + dy) * width + root - 1,
                    (BOTTOM + dy) * width + root + 2, (byte) 50);
        }
        for (int dy = 9; dy <= 10; dy++)
            Arrays.fill(raster, (BOTTOM + dy) * width + x - 25,
                    (BOTTOM + dy) * width + x + 33, (byte) 120);
        if (beam) {
            for (int dy = 19; dy <= 25; dy++)
                Arrays.fill(raster, (BOTTOM + dy) * width + x - 15,
                        (BOTTOM + dy) * width + x + 31, (byte) 35);
        }
        return raster;
    }
}
