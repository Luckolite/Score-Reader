// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class ClippedPairBoundaryTest {
    private static final int WIDTH = 1600, HEIGHT = 640, GAP = 14;
    private static final int UPPER = 230, LOWER = 390, CLIPPED = 835, MISSING = 1210;
    private static final int END = 1450;
    private static final List<Integer> CUTS = List.of(100, 500, CLIPPED, 1000, END);

    @Test public void replaceOnlyAnUnsupportedStaffExtentWithTheSourceJoinedDivider() {
        byte[] source = printedPair();
        var repaired = repair(source, source.clone());
        assertEquals(5, repaired.size());
        assertEquals(500, repaired.get(1).intValue());
        assertEquals(1000, repaired.get(2).intValue());
        assertEquals(MISSING, repaired.get(3), 6);

        byte[] noSourceDivider = source.clone();
        int top = UPPER, bottom = LOWER - 4 * GAP;
        for (int y = top + 1; y < bottom; y++) noSourceDivider[y * WIDTH + MISSING] = (byte) 255;
        assertEquals(CUTS, repair(noSourceDivider, source));

        byte[] validSingleStaffCut = source.clone();
        for (int y = UPPER - 4 * GAP; y <= UPPER; y++)
            validSingleStaffCut[y * WIDTH + CLIPPED] = 25;
        assertEquals(CUTS, repair(validSingleStaffCut, validSingleStaffCut.clone()));
    }

    private static List<Integer> repair(byte[] source, byte[] prepared) {
        var upper = new OmrMeasurePostProcessor.StaffRun(
                UPPER - 4 * GAP, UPPER, GAP, 100, CLIPPED, List.of(100, CLIPPED), .03f,
                StaffPitchTrack.linear(WIDTH, UPPER, GAP, .03f));
        var lower = new OmrMeasurePostProcessor.StaffRun(
                LOWER - 4 * GAP, LOWER, GAP, 100, END, List.of(100, 500, 1000, END), -.025f,
                StaffPitchTrack.linear(WIDTH, LOWER, GAP, -.025f));
        var system = new OmrMeasurePostProcessor.SystemRun(upper);
        system.members.add(lower);
        system.lastStaff = lower;
        system.bottom = lower.bottom();
        system.boundaries = CUTS;
        CurvedSystemOpening.replaceClippedPairBoundary(List.of(system), prepared, source, WIDTH, HEIGHT);
        return system.boundaries;
    }

    private static byte[] printedPair() {
        byte[] raster = new byte[WIDTH * HEIGHT];
        Arrays.fill(raster, (byte) 255);
        for (int x = 100; x <= END; x++) for (int line = 0; line < 5; line++) {
            raster[(UPPER - line * GAP) * WIDTH + x] = 30;
            raster[(LOWER - line * GAP) * WIDTH + x] = 30;
        }
        for (int x : new int[] {100, 500, 1000, MISSING, END})
            for (int y = UPPER - 4 * GAP; y <= LOWER; y++)
                raster[y * WIDTH + x] = 25;
        return raster;
    }
}
