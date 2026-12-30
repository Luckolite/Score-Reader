// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class ReturningFlagArmsTest {
    private static final int W = 160, H = 180, X = 50, TIP = 30;

    private static byte[] mark(int gap, int paper, int arms, boolean tail) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) paper);
        for (int i = 0; i < 5; i++)
            Arrays.fill(ink, (TIP + i * gap) * W, (TIP + i * gap + 2) * W, (byte) 50);
        for (int y = TIP; y <= TIP + 4 * gap; y++)
            Arrays.fill(ink, y * W + X, y * W + X + 2, (byte) 16);
        for (int branch = 0; branch < arms; branch++)
            for (int c = 0; c <= gap; c++) {
                int y = TIP + c + gap * (5 + branch * 7) / 8;
                for (int dy = -1; dy <= 1; dy++) ink[(y + dy) * W + X + c] = 22;
            }
        if (tail)
            for (int y = TIP + gap + gap / 2; y <= TIP + gap * 13 / 4; y++)
                Arrays.fill(ink, y * W + X + gap, y * W + X + gap + 2, (byte) 22);
        return ink;
    }

    private static boolean seen(byte[] a, byte[] b, int gap, int shift) {
        return PairedTremoloInk.doubleFlagReturn(a, b, W, H, X, TIP + shift,
                X - gap * .5f, TIP + 4 * gap, gap);
    }

    @Test public void displacedTipStillOwnsTwoArmsAcrossStaffRules() {
        for (int gap : new int[]{12, 16, 20})
            for (int shift = -1; shift <= 1; shift++)
                assertTrue(seen(mark(gap, 255, 2, true), mark(gap, 160, 2, true), gap, shift));
    }

    @Test public void singleFlagRuleAndUnjoinedRailsCannotEstablishTwoArms() {
        for (int gap : new int[]{12, 16, 20}) {
            byte[] both = mark(gap, 255, 2, true);
            assertFalse(seen(both, mark(gap, 160, 1, true), gap, 0));
            assertFalse(seen(mark(gap, 255, 1, true), mark(gap, 160, 1, true), gap, 0));
            assertFalse(seen(mark(gap, 255, 2, false), mark(gap, 160, 2, false), gap, 0));
            assertFalse(seen(both, both, gap, 0));
            assertFalse(seen(both, null, gap, 0));
        }
    }
}
