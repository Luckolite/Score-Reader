// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class CrossingArcTest {
    private static boolean trace(int reach, int thickness, int breakAt, int curve) {
        byte[] ink = new byte[160 * 160];
        Arrays.fill(ink, (byte) 255);
        for (int dx = -reach; dx <= reach; dx++) {
            if (dx == breakAt) continue;
            int center = 40 + Math.round(.15f * dx + curve * .0015f * dx * dx);
            for (int row = center - thickness; row <= center + thickness; row++)
                ink[row * 160 + 80 + dx] = 0;
        }
        for (int y = 23; y <= 83; y++) ink[y * 160 + 80] = 0;
        return PrintedRuleInkOwnership.matchesLedgerStack(ink, 160, 160, 80, 40, 80, 20, 0, 170);
    }

    @Test public void longCurvedStrokeContinuesAcrossStem() {
        assertTrue(trace(46, 2, 60, 1));
        assertTrue(trace(46, 2, 60, -1));
    }

    @Test public void localStrokeAndUnrelatedInkStayAvailable() {
        assertFalse(trace(15, 2, 60, 1));
        assertFalse(trace(46, 2, 20, 1));
        assertFalse(trace(46, 2, 60, 0));
        assertFalse(trace(46, 5, 60, 1));
    }
}
