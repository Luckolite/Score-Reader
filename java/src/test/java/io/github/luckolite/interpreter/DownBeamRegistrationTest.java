// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import org.junit.Test;

public class DownBeamRegistrationTest {
    private static final int W = 160, H = 220;
    private final byte[] ink = new byte[W * H];

    public DownBeamRegistrationTest() {
        Arrays.fill(ink, (byte) 255);
    }

    private void fill(int x, int y, int w, int h) {
        for (int r = y; r < y + h; r++)
            Arrays.fill(ink, r * W + x, r * W + x + w, (byte) 0);
    }

    @Test public void incompleteMaskUsesTheFullInkRunButNotAStaffLine() {
        fill(40, 41, 21, 20);
        assertEquals(50.5f, BeamJunctionOwnership.fullHeadRow(ink, W, H, 50, 45, 20), 0);
        fill(85, 51, 28, 3);
        assertEquals(-1, BeamJunctionOwnership.fullHeadRow(ink, W, H, 100, 48, 20), 0);
        assertEquals(-1, BeamJunctionOwnership.fullHeadRow(ink, W, H, 5, 48, 20), 0);
        fill(85, 40, 28, 31);
        assertEquals(-1, BeamJunctionOwnership.fullHeadRow(ink, W, H, 100, 54, 20), 0);
    }

    @Test public void continuousRailNeedsBothPrintedShafts() {
        fill(39, 99, 47, 11);
        fill(39, 50, 2, 55);
        assertEquals(-1, line());
        fill(84, 42, 2, 64);
        assertEquals(104, line(), 3);
        fill(55, 84, 19, 43);
        assertEquals(-1, line());
    }

    @Test public void aStemPairWithoutBeamIsNotAnAttackWitness() {
        fill(39, 50, 2, 55);
        fill(84, 42, 2, 64);
        fill(39, 103, 47, 3);
        assertEquals(-1, line());
    }

    private int line() {
        return BeamJunctionOwnership.downBeamLine(ink, W, H, 50, 50, 95, 42, 20);
    }
}
