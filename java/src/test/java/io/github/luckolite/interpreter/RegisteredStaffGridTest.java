// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class RegisteredStaffGridTest {
    private static final int WIDTH = 260, HEIGHT = 100, TOP = 24, BOTTOM = 64, GAP = 10;

    @Test
    public void provesLeanOnlyWithFiniteUnclaimedInkOnBothRasters() {
        byte[] raw = staffRaster(230), labels = new byte[raw.length];
        for (int row = TOP; row <= BOTTOM; row++) {
            int column = 100 + Math.round(4 * (row - TOP) / 40f);
            raw[row * WIDTH + column] = 20;
            labels[row * WIDTH + column] = OmrMeasurePostProcessor.STEM_OR_REST;
        }
        byte[] prepared = raw.clone();
        assertTrue(divider(labels, prepared, raw) > 0);
        assertEquals(0, divider(labels, prepared, staffRaster(230)));
        byte[] open = raw.clone();
        for (int row = BOTTOM + 1; row <= BOTTOM + GAP; row++) open[row * WIDTH + 104] = 20;
        assertEquals(0, divider(labels, prepared, open));
        for (int row = 43; row <= 45; row++) labels[row * WIDTH + 103] = OmrMeasurePostProcessor.NOTEHEAD;
        assertEquals(0, divider(labels, prepared, raw));
    }

    @Test
    public void removesUnruledMarginAfterIndependentlyClosedStaff() {
        byte[] raw = staffRaster(140), labels = new byte[raw.length];
        for (int y = TOP; y <= BOTTOM; y++) raw[y * WIDTH + 140] = 20;
        assertEquals(140, endpoint(labels, raw.clone(), raw, staff(235, 140), 235));
        assertEquals(235, endpoint(labels, staffRaster(235), raw, staff(235, 140), 235));
    }

    @Test
    public void restoresOriginalExtentOnlyWhenBothRastersCarryTheExcludedHead() {
        byte[] raw = staffRaster(220), labels = new byte[raw.length];
        for (int y = 39; y <= 46; y++) for (int x = 166; x <= 174; x++) {
            labels[y * WIDTH + x] = OmrMeasurePostProcessor.NOTEHEAD;
            raw[y * WIDTH + x] = 20;
        }
        assertEquals(220, endpoint(labels, raw.clone(), raw, staff(220, 150), 140));
        assertEquals(140, endpoint(labels, staffRaster(140), raw, staff(220, 150), 140));
        assertEquals(140, endpoint(new byte[raw.length], raw.clone(), raw, staff(220, 150), 140));
    }

    private static int divider(byte[] labels, byte[] prepared, byte[] source) {
        return OmrMeasurePostProcessor.orientedDividerAt(labels, prepared, source,
                WIDTH, HEIGHT, 102, TOP, BOTTOM, GAP);
    }

    private static int endpoint(byte[] labels, byte[] prepared, byte[] source,
            OmrMeasurePostProcessor.StaffRun staff, int trimmed) {
        return OmrMeasurePostProcessor.corroboratedStaffEnd(labels, prepared, source, WIDTH, HEIGHT, staff, trimmed);
    }

    private static OmrMeasurePostProcessor.StaffRun staff(int right, int lastInterior) {
        return new OmrMeasurePostProcessor.StaffRun(TOP, BOTTOM, GAP, 20, right,
                List.of(20, 65, lastInterior, right), 0);
    }

    private static byte[] staffRaster(int right) {
        byte[] raster = new byte[WIDTH * HEIGHT];
        Arrays.fill(raster, (byte) 245);
        for (int row = TOP; row <= BOTTOM; row += GAP)
            Arrays.fill(raster, row * WIDTH + 20, row * WIDTH + right + 1, (byte) 40);
        return raster;
    }
}
