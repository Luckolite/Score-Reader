// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class LocalPairedGridTest {
    private static final int WIDTH = 1200, HEIGHT = 620, GAP = 14;
    private static final int START = 350, DIVIDER = 680, CLOSING = 1020, FAR = 1100;
    private static final int UPPER = 230, LOWER = 390;
    private static final List<Integer> CUTS = List.of(100, START, CLOSING, FAR);

    @Test public void checksLocalRailsBeforeRestoringDividerOrDroppingOuterEdge() {
        byte[] source = printedPair(CLOSING);
        var repaired = repair(source, source.clone(), new byte[source.length]);
        assertEquals(4, repaired.size());
        assertEquals(DIVIDER, repaired.get(2), 2);
        assertEquals(CLOSING, repaired.get(3).intValue());

        byte[] preparedOnly = source.clone();
        for (int y = floor(UPPER, DIVIDER); y < floor(LOWER, DIVIDER) - 4 * GAP; y++)
            preparedOnly[y * WIDTH + DIVIDER] = (byte) 255;
        assertEquals(List.of(100, START, CLOSING), repair(preparedOnly, source, new byte[source.length]));

        byte[] exteriorHead = new byte[source.length];
        int note = CLOSING + 3 * GAP;
        exteriorHead[floor(LOWER, note) * WIDTH + note] = OmrMeasurePostProcessor.NOTEHEAD;
        assertEquals(FAR, repair(source, source.clone(), exteriorHead).get(4).intValue());

        byte[] continued = printedPair(FAR);
        assertEquals(FAR, repair(continued, continued.clone(), new byte[continued.length]).get(4).intValue());
    }

    private static List<Integer> repair(byte[] source, byte[] prepared, byte[] labels) {
        var upper = new OmrMeasurePostProcessor.StaffRun(UPPER - 4 * GAP, UPPER, GAP, 100, CLOSING,
                List.of(100, START, CLOSING), 0, StaffPitchTrack.linear(WIDTH, UPPER, GAP, 0));
        var lower = new OmrMeasurePostProcessor.StaffRun(LOWER - 4 * GAP, LOWER, GAP, 100, FAR,
                CUTS, 0, StaffPitchTrack.linear(WIDTH, LOWER, GAP, -.034f));
        var system = new OmrMeasurePostProcessor.SystemRun(upper);
        system.members.add(lower);
        system.lastStaff = lower;
        system.bottom = lower.bottom();
        system.boundaries = CUTS;
        CurvedSystemOpening.trimOrphanPairedClosings(List.of(system), labels, prepared, source, WIDTH, HEIGHT);
        CurvedSystemOpening.recoverLocalPairDividers(List.of(system), prepared, source, WIDTH, HEIGHT);
        return system.boundaries;
    }

    private static byte[] printedPair(int edge) {
        byte[] raster = new byte[WIDTH * HEIGHT];
        Arrays.fill(raster, (byte) 255);
        for (int x = 100; x <= edge; x++)
            for (int line = 0; line < 5; line++) {
                raster[(floor(UPPER, x) - line * GAP) * WIDTH + x] = 30;
                raster[(floor(LOWER, x) - line * GAP) * WIDTH + x] = 30;
            }
        for (int x : new int[] {100, START, DIVIDER, CLOSING, FAR})
            for (int y = floor(UPPER, x) - 4 * GAP; y <= floor(LOWER, x); y++)
                raster[y * WIDTH + x] = 25;
        return raster;
    }

    private static int floor(int center, int x) {
        return Math.round(center - .034f * (x - WIDTH * .5f));
    }
}
