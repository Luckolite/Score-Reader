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

    @Test
    public void provesAnInteriorDividerWithoutAPageWideStaffTrack() {
        int width = 900, height = 170, top = 62, bottom = 102, x = 437;
        var cuts = List.of(60, 172, 287, 590, 706, 819);
        byte[] rails = new byte[width * height], labels = new byte[rails.length];
        Arrays.fill(rails, (byte) 218);
        for (int y = top; y <= bottom; y += GAP)
            Arrays.fill(rails, y * width + 60, y * width + 820, (byte) 34);
        byte[] withRule = rails.clone();
        for (int y = top; y <= bottom; y++) {
            withRule[y * width + x] = 24;
            withRule[y * width + x + 1] = 24;
            labels[y * width + x] = OmrMeasurePostProcessor.STEM_OR_REST;
        }
        var staff = new OmrMeasurePostProcessor.StaffRun(top, bottom, GAP, 60, 819, cuts, 0);
        var supported = new OmrMeasurePostProcessor.SystemRun(staff);
        var unsupported = new OmrMeasurePostProcessor.SystemRun(staff);
        OmrMeasurePostProcessor.recoverOrientedSingleStaffDividers(
                List.of(supported), labels, withRule.clone(), withRule, width, height, true);
        OmrMeasurePostProcessor.recoverOrientedSingleStaffDividers(
                List.of(unsupported), labels, rails, withRule, width, height, true);
        assertEquals(cuts.size() + 1, supported.boundaries.size());
        assertTrue(supported.boundaries.stream().anyMatch(cut -> Math.abs(cut - x) <= 1));
        assertEquals(cuts, unsupported.boundaries);
    }


    @Test
    public void recoversOnlyRulesIndependentOfExteriorHeadsAndBeams() {
        for (int side : new int[]{-1, 1}) {
            for (int offset : new int[]{0, 2}) {
                byte[] raw = staffRaster(230), labels = new byte[raw.length];
                for (int y = TOP; y <= BOTTOM; y++) {
                    raw[y * WIDTH + 102] = 20;
                    labels[y * WIDTH + 102] = OmrMeasurePostProcessor.STEM_OR_REST;
                }
                // A nearby ledger head does not own the rule across a strip of paper.
                for (int y = TOP - 8 - offset; y <= TOP - 2 - offset; y++)
                    for (int x = 105; x <= 113; x++) {
                        raw[y * WIDTH + x] = 20;
                        labels[y * WIDTH + x] = OmrMeasurePostProcessor.NOTEHEAD;
                    }
                for (int y = BOTTOM; y <= BOTTOM + 3; y++)
                    for (int dx = 0; dx <= 15; dx++) raw[y * WIDTH + 102 + side * dx] = 20;
                assertTrue(divider(labels, raw.clone(), raw) > 0);
                for (int y = TOP - 7 - offset; y < TOP; y++) {
                    raw[y * WIDTH + 102] = 110;
                    if (y <= TOP - 2 - offset) {
                        raw[y * WIDTH + 103] = 70;
                        raw[y * WIDTH + 104] = 30;
                    }
                }
                assertEquals(0, divider(labels, raw.clone(), raw));
            }
        }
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

    @Test public void rejectsBeamedStemsInEitherDirection() {
        for (int direction : new int[]{-1, 1}) {
            byte[] raw = staffRaster(230), labels = new byte[raw.length];
            for (int y = TOP; y <= BOTTOM; y++) {
                raw[y * WIDTH + 102] = 20;
                labels[y * WIDTH + 102] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
            int beam = direction > 0 ? TOP : BOTTOM;
            int head = direction > 0 ? BOTTOM : TOP;
            for (int dy = 0; dy < 4; dy++) for (int dx = 0; dx <= GAP; dx++) {
                int p = (beam - direction * dy) * WIDTH + 102 + dx;
                raw[p] = 20;
                labels[p] = OmrMeasurePostProcessor.SYMBOL;
            }
            assertTrue(divider(labels, raw.clone(), raw) > 0);
            for (int dy = 1; dy <= 6; dy++) for (int dx = 0; dx <= GAP; dx++) {
                int p = (head + direction * dy) * WIDTH + 102 - direction * dx;
                raw[p] = 20;
                labels[p] = OmrMeasurePostProcessor.NOTEHEAD;
            }
            assertEquals(0, divider(labels, raw.clone(), raw));
        }
    }
}
