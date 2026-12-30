// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class PairMemberEdgeTest {
    private static final int WIDTH = 900, HEIGHT = 420, GAP = 12;
    private static final int UPPER = 124, LOWER = 264, EDGE = 560;
    private static final List<Integer> SHARED = List.of(80, 245, 420, 690, 817);
    private static final List<Integer> EXTRA = List.of(80, 245, 420, EDGE, 690, 817);

    @Test public void disregardsAClippedMemberEdgeInsideTheJointMeasure() throws Exception {
        assertEquals(SHARED, resolve(true, false, false));
    }
    @Test public void retainsAnIndependentlyPrintedRuleAtTheSameEdge() throws Exception {
        assertEquals(EXTRA, resolve(true, true, true));
    }
    @Test public void respectsARulePresentInOnlyTheOriginalRaster() throws Exception {
        assertEquals(EXTRA, resolve(true, true, false));
    }
    @Test public void leavesIndependentStavesAloneWhenThereIsNoPairedConvention() throws Exception {
        assertEquals(EXTRA, resolve(false, false, false));
    }
    private List<Integer> resolve(boolean joined, boolean rawRule, boolean preparedRule) throws Exception {
        var upper = new OmrMeasurePostProcessor.StaffRun(UPPER, UPPER + 4 * GAP,
                GAP, 80, EDGE, List.of(80, 245, 420, EDGE), 0);
        var lower = new OmrMeasurePostProcessor.StaffRun(LOWER, LOWER + 4 * GAP,
                GAP, 80, 817, SHARED, 0);
        var row = new OmrMeasurePostProcessor.SystemRun(upper);
        row.members.add(lower);
        row.lastStaff = lower;
        row.boundaries = EXTRA;
        var method = OmrMeasurePostProcessor.class.getDeclaredMethod("reconcileUnsupportedMemberCuts",
                OmrMeasurePostProcessor.SystemRun.class, byte[].class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        return (List<Integer>)method.invoke(null, row, new byte[WIDTH * HEIGHT],
                image(joined, preparedRule), image(joined, rawRule), WIDTH, HEIGHT);
    }
    private static byte[] image(boolean joined, boolean independentRule) {
        var ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 235);
        for (int staff : new int[]{UPPER, LOWER}) {
            for (int line = 0; line < 5; line++)
                Arrays.fill(ink, (staff + line * GAP) * WIDTH + 80, (staff + line * GAP) * WIDTH + 818, (byte) 52);
        }
        for (int x : SHARED)
            for (int y = UPPER; y <= LOWER + 4 * GAP; y++)
                if (joined || y <= UPPER + 4 * GAP || y >= LOWER) ink[y * WIDTH + x] = 36;
        if (independentRule)
            for (int y = LOWER; y <= LOWER + 4 * GAP; y++) ink[y * WIDTH + EDGE] = 36;
        return ink;
    }
}
