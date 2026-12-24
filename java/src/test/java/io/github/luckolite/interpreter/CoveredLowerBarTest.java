// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class CoveredLowerBarTest {
    static final int W = 128, H = 340, X = 64, TOP = 30, UPPER = 110, LOWER = 230, BOTTOM = 310;
    final byte[] labels = new byte[W * H], gray = new byte[W * H];

    private boolean check(int drift, int blankStart, int blankEnd, int radius, boolean marked, int extension) {
        Arrays.fill(gray, (byte) 255);
        for (int y = TOP; y <= BOTTOM + extension; y++) {
            if (y >= blankStart && y <= blankEnd) continue;
            int k = y * W + Math.round(X + (y - 170) * drift / 280f);
            Arrays.fill(gray, k - radius, k + radius + 1, (byte) 0);
            if (marked) labels[k] = OmrMeasurePostProcessor.STEM_OR_REST;
        }
        return OmrMeasurePostProcessor.coveredLowerBar(labels, gray, W, H, X, TOP, UPPER,
                LOWER, BOTTOM, 6, 20);
    }

    @Test public void recoversFiniteRuleOccludedInLowerStaff() {
        assertTrue(check(4, 240, 263, 2, true, 0));
    }
    @Test public void supportsReverseSlope() {
        assertTrue(check(-4, 235, 258, 2, true, 0));
    }
    @Test public void rejectsDisconnectedStems() {
        assertFalse(check(0, 181, 182, 2, true, 0));
    }
    @Test public void mustReachLastSpace() {
        assertFalse(check(0, 293, 310, 2, true, 0));
    }
    @Test public void rejectsUnlabelledLine() {
        assertFalse(check(0, 240, 258, 2, false, 0));
    }
    @Test public void rejectsHeavyInk() {
        assertFalse(check(0, 240, 258, 8, true, 0));
    }
    @Test public void rejectsContinuationPastStaff() {
        assertFalse(check(0, 240, 258, 2, true, 19));
    }
}
