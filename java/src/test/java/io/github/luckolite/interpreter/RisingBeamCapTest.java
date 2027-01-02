// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RisingBeamCapTest {
    private final byte[] ink = new byte[100 * 100];
    private final int[] left = {20, 75, 1}, right = {64, 63, 1};

    private boolean beam() {
        return BeamJunctionOwnership.risingBeamInk(ink, 100, 100, left, right, 20f);
    }

    public RisingBeamCapTest() {
        Arrays.fill(ink, (byte) 245);
        for (int x = 20; x <= 64; x++) {
            int bottom = Math.round(75 - 12f * (x - 20) / 44);
            for (int y = bottom - 12; y <= bottom; y++) ink[y * 100 + x] = 0;
        }
    }

    @Test public void allowsSingleStaffCrossing() {
        Arrays.fill(ink, 5720, 5765, (byte) 0);
        assertTrue(beam());
    }

    @Test public void missingRailIsNotEvidence() {
        for (int y = 48; y <= 76; y++) Arrays.fill(ink, y * 100 + 41, y * 100 + 46, (byte) 245);
        assertFalse(beam());
    }

    @Test public void opposingBodySurvives() {
        for (int y = 60; y <= 78; y++) Arrays.fill(ink, y * 100 + 36, y * 100 + 55, (byte) 0);
        assertFalse(beam());
    }
}
