// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class AsymmetricEdgeStaffTest {
    private static final int WIDTH = 480, HEIGHT = 160, TOP = 50, GAP = 10;

    @Test
    public void isolatedEdgeStreakDoesNotOwnTheUnsupportedInterior() {
        for (boolean rightEdge : new boolean[] {false, true}) {
            var staff = broadStaff(rightEdge);
            int edge = rightEdge ? staff.right() : staff.left();
            byte[] paper = raster();
            int from = rightEdge ? edge - 15 : edge;
            int to = rightEdge ? edge : edge + 15;
            rules(paper, from, to);
            assertTrue(rejected(staff, paper.clone(), paper));
        }
    }

    @Test
    public void croppedStaffSupportedByEitherRasterIsRetained() {
        var staff = broadStaff(false);
        byte[] printed = raster();
        rules(printed, 44, 285);
        assertFalse(rejected(staff, raster(), printed));
        assertFalse(rejected(staff, printed, raster()));
    }

    @Test
    public void shortPrintedPocketSurvivesEvenWhenItsExtentWasOverestimated() {
        var staff = broadStaff(false);
        byte[] printed = raster();
        rules(printed, 5, 48);
        assertFalse(rejected(staff, raster(), printed));
        assertFalse(rejected(staff, printed, raster()));
        var shortStaff = new OmrMeasurePostProcessor.StaffRun(TOP, TOP + 4 * GAP, GAP,
                5, 48, List.of(5, 48), 0);
        assertFalse(rejected(shortStaff, raster(), printed));
    }

    private static OmrMeasurePostProcessor.StaffRun broadStaff(boolean rightEdge) {
        int left = rightEdge ? 147 : 5;
        int right = rightEdge ? 474 : 332;
        return new OmrMeasurePostProcessor.StaffRun(TOP, TOP + 4 * GAP, GAP,
                left, right, List.of(left, rightEdge ? right - 44 : left + 44, right), 0);
    }

    private static boolean rejected(OmrMeasurePostProcessor.StaffRun staff, byte[] prepared, byte[] raw) {
        return OmrMeasurePostProcessor.unsupportedAsymmetricEdgeStaff(prepared, raw, WIDTH, HEIGHT, staff);
    }

    private static byte[] raster() {
        byte[] pixels = new byte[WIDTH * HEIGHT];
        Arrays.fill(pixels, (byte) 245);
        return pixels;
    }

    private static void rules(byte[] pixels, int from, int to) {
        for (int row = TOP; row <= TOP + 4 * GAP; row += GAP)
            Arrays.fill(pixels, row * WIDTH + from, row * WIDTH + to + 1, (byte) 25);
    }
}
