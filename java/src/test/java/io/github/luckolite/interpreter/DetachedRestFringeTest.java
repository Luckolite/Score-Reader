// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import org.junit.Test;

public class DetachedRestFringeTest {
    private static final int W = 100, FOOT = 56, LAST = 61;
    private final byte[] gray = new byte[W * 96];
    private final int[] rows = new int[96];
    private final boolean[] line = new boolean[96];

    public DetachedRestFringeTest() {
        Arrays.fill(gray, (byte) 255);
        Arrays.fill(line, FOOT + 1, LAST, true);
        Arrays.fill(gray, 59 * W + 19, 59 * W + 77, (byte) 64);
        Arrays.fill(gray, FOOT * W + 45, FOOT * W + 49, (byte) 44);
        Arrays.fill(gray, LAST * W + 52, LAST * W + 54, (byte) 158);
        rows[LAST] = 2;
        rows[FOOT] = 4;
    }

    private int tail() {
        return FlaggedRestContourEvidence.detachedRuleFringe(
                gray, W, 59, 14, 37, 54, 33, LAST, 0, line, rows);
    }

    @Test public void maskedRuleWithDetachedFaintInk() {
        assertEquals(FOOT, tail());
        gray[LAST * W + 52] = 60;
        assertEquals(LAST, tail());
    }

    @Test public void narrowContinuationStillOwnsTheTail() {
        gray[LAST * W + 52] = (byte) 255;
        gray[LAST * W + 48] = (byte) 150;
        assertEquals(LAST, tail());
    }

    @Test public void requiresIndependentHorizontalSupportOnBothSides() {
        Arrays.fill(gray, 59 * W + 55, 59 * W + 77, (byte) 255);
        assertEquals(LAST, tail());
    }

    @Test public void gapWithoutAnUnbrokenMaskIsNotAFringe() {
        line[58] = false;
        assertEquals(LAST, tail());
    }
}
