// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;

public class StretchedLedgerDepthTest {
    private static final int W = 240, H = 260;

    private static byte[] staff() {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int y = 80; y <= 160; y += 20)
            for (int dy = 0; dy < 2; dy++) Arrays.fill(ink, (y + dy) * W, (y + dy + 1) * W, (byte) 0);
        for (int y = 186; y <= 189; y++) Arrays.fill(ink, y * W + 100, y * W + 141, (byte) 0);
        return ink;
    }

    @Test public void extendedSpaceOrSecondRuleIsMeasuredFromThePaper() {
        var g = staff();
        assertEquals(3, LedgerPitchInk.lowerDepth(g, W, H, 120, 205, 20, 5));
        for (int y = 208; y <= 211; y++) Arrays.fill(g, y * W + 103, y * W + 141, (byte) 0);
        assertEquals(4, LedgerPitchInk.lowerDepth(g, W, H, 120, 210, 20, 5));
        assertEquals(5, LedgerPitchInk.lowerDepth(g, W, H, 120, 223, 20, 6));
    }

    @Test public void missingStaffLineAndOuterCropsAbstain() {
        var g = staff();
        Arrays.fill(g, 80 * W, 82 * W, (byte) 255);
        assertEquals(0, LedgerPitchInk.lowerDepth(g, W, H, 120, 205, 20, 5));
        assertEquals(0, LedgerPitchInk.lowerDepth(staff(), W, H, 38, 205, 20, 5));
        assertEquals(0, LedgerPitchInk.lowerDepth(staff(), W, H, 120, 205, 20, 9));
    }
}
