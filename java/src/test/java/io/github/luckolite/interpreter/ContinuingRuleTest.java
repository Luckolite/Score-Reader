// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ContinuingRuleTest {
    private static final int W = 160;
    private final byte[] ink = new byte[W * W];
    private final int[] a = {48, 80, 1}, b = {112, 72, 1};

    private void band(int from, int to, int delta, int thickness) {
        for (int x = from; x <= to; x++) {
            int bottom = Math.round(80 - (x - 48) / 8f) + delta;
            for (int y = bottom - thickness + 1; y <= bottom; y++) ink[y * W + x] = 25;
        }
    }

    private void staff() {
        Arrays.fill(ink, (byte) 250);
        for (int dy = -16; dy <= 16; dy += 16) band(8, 150, dy, 4);
    }

    private boolean rule() {
        return FilledSparseBeamHead.continuingRule(ink, W, W, a, b, 16);
    }

    @Test public void tiltedStaffContinuesInBothDirections() {
        staff();
        assertTrue(rule());
        assertTrue(FilledSparseBeamHead.continuingRule(ink, W, W, b, a, 16));
    }

    @Test public void reinforcementProtectsBeamAcrossRuling() {
        staff();
        band(48, 112, 0, 6);
        assertFalse(rule());
    }

    @Test public void isolatedRailIsNotStaffEvidence() {
        Arrays.fill(ink, (byte) 250);
        band(8, 150, 0, 4);
        assertFalse(rule());
    }

    @Test public void finiteBeamBetweenParallelRulesDoesNotContinue() {
        Arrays.fill(ink, (byte) 250);
        band(8, 150, -16, 4);
        band(8, 150, 16, 4);
        band(8, 112, 0, 4);
        assertFalse(rule());
    }

    @Test public void clippedSamplesAbstain() {
        staff();
        a[0] = 3;
        assertFalse(rule());
        a[0] = 48;
        a[1] = 2;
        assertFalse(rule());
    }
}
