// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original width profiles with two rounded flags joined by a masked staff valley. */
public class MergedRestBulbsTest {
    private List<?> bulbs(int[] widths, boolean[] mask, float gap) throws Exception {
        var method =
                FlaggedRestContourEvidence.class.getDeclaredMethod(
                        "restBulbs",
                        int[].class,
                        boolean[].class,
                        int.class,
                        int.class,
                        int.class,
                        float.class,
                        boolean.class);
        method.setAccessible(true);
        return (List<?>) method.invoke(null, widths, mask, 0, 0, widths.length - 1, gap, false);
    }

    private int[] paired() {
        return new int[] {
            2, 4, 8, 12, 15, 16, 16, 15, 13, 11, 10, 10, 10, 10, 10, 10, 10, 11, 13, 15, 16, 16, 15,
            12, 8, 5, 4, 3, 3, 3, 2, 2, 2, 1
        };
    }

    @Test
    public void broadStaffMaskCannotMergeTwoRoundedFlags() throws Exception {
        int[] widths = paired();
        boolean[] mask = new boolean[widths.length];
        for (int i = 11; i <= 15; i++) {
            mask[i] = true;
            widths[i] = 0;
        }
        assertEquals(2, bulbs(widths, mask, 16).size());
    }

    @Test
    public void visibleValleySeparatesTwoBulbsEvenAboveWidthThreshold() throws Exception {
        int[] widths = paired();
        assertEquals(2, bulbs(widths, new boolean[widths.length], 16).size());
    }

    @Test
    public void singleBroadRoundedBulbRemainsOneFlag() throws Exception {
        int[] widths = {2, 5, 9, 12, 14, 16, 16, 15, 14, 13, 12, 10, 8, 5, 3, 3, 3, 2, 2, 1};
        assertEquals(1, bulbs(widths, new boolean[widths.length], 16).size());
    }

    @Test
    public void ordinarySingleBulbKeepsOriginalBandCenter() throws Exception {
        int[] widths = {2, 5, 9, 12, 14, 16, 16, 15, 14, 13, 12, 10, 8, 5, 3, 3, 3, 2, 2, 1};
        assertEquals(List.of(6), bulbs(widths, new boolean[widths.length], 16));
    }

    @Test
    public void flatPlateauDoesNotInventSecondFlag() throws Exception {
        int[] widths = new int[34];
        java.util.Arrays.fill(widths, 0, 24, 14);
        assertEquals(1, bulbs(widths, new boolean[widths.length], 16).size());
    }

    @Test
    public void tinyWidthNoiseDoesNotSplitOneBulb() throws Exception {
        int[] widths = paired();
        for (int i = 4; i <= 22; i++) widths[i] = 14 - (i % 3 == 0 ? 1 : 0);
        assertEquals(1, bulbs(widths, new boolean[widths.length], 16).size());
    }


    @Test public void shortDoubleBulbNeedsOpenWaistAndThinFoot() {
        assertTrue(shortRest(false, false, false));
        assertFalse(shortRest(true, false, false));
        assertFalse(shortRest(false, true, false));
        assertFalse(shortRest(false, false, true));
    }

    private static boolean shortRest(boolean closed, boolean broken, boolean broadFoot) {
        int width = 180;
        byte[] ink = new byte[width * 164];
        java.util.Arrays.fill(ink, (byte) 255);
        int left = 72, top = 52, first = top + 16;
        for (int row = 0; row < 37; row++) {
            if (broken && row == 22) continue;
            for (int x = 0; x < 21; x++) {
                boolean bulb = row < 12 ? x >= 4
                        : row < 20 ? x >= 3 && x <= 17 && (closed || x <= 8 || x >= 14)
                        : row < 27 ? x <= 15 : x >= (broadFoot ? 4 : 10) && x <= 13;
                if (bulb) ink[(first + row) * width + left + x] = 0;
            }
        }
        return FlaggedRestContourEvidence.shortDoubleBulb(
                ink, width, left, left + 20, first, first + 36, top, 16);
    }


    @Test public void broadQuarterNeedsBothTurnsAndTheShortFoot() {
        assertTrue(broadQuarter(false, false, false));
        assertFalse(broadQuarter(true, false, false));
        assertFalse(broadQuarter(false, true, false));
        assertFalse(broadQuarter(false, false, true));
    }

    private static boolean broadQuarter(boolean upright, boolean fused, boolean broken) {
        int width = 136, left = 61, top = 43, first = top + 6;
        byte[] ink = new byte[width * 148];
        java.util.Arrays.fill(ink, (byte) 255);
        for (int row = 0; row < 53; row++) {
            int center = row < 12 ? (upright ? 9 : 3 + row / 2)
                    : row < 22 ? 9 : row < 36 ? 8 : 8 - (row - 36) / 2;
            int radius = row < 12 || row >= 42 ? 2 : row < 22 || row >= 33 || fused ? 6 : 3;
            if (broken && row >= 42) continue;
            for (int x = Math.max(0, center - radius); x <= Math.min(15, center + radius); x++)
                ink[(first + row) * width + left + x] = 0;
        }
        return FlaggedRestContourEvidence.broadQuarter(ink, width, left, left + 15, first,
                first + 52, top, 16, java.util.List.of(), java.util.List.of(),
                new SixteenthRestDetector.Staff(top, top + 64, 16, 0, 1));
    }
}
