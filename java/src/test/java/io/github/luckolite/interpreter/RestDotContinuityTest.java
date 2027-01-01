// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.*;
import org.junit.Test;

public final class RestDotContinuityTest {
    private static final int W = 220, H = 140;

    private static int dots(int direction, int tails, int width, boolean detached, boolean budgeted) {
        int gap = 20, top = 24;
        var staff = new SixteenthRestDetector.Staff(top, top + 4 * gap, gap, 0, 1);
        byte[] image = new byte[W * H];
        Arrays.fill(image, (byte) 244);
        for (int i = 0; i < 5; i++) {
            int y = top + gap * i;
            Arrays.fill(image, W * (y - 2), W * (y + 3), (byte) 32);
        }
        // Two marks, each touching the edge of a staff line. Only tails
        // continue across the line to the other side.
        int rule = top + (direction < 0 ? gap : 2 * gap);
        for (int i = 0; i < 2; i++) {
            int left = 92 + 14 * i;
            for (int d = 3; d <= 9; d++) {
                int p = (rule - direction * d) * W + left;
                Arrays.fill(image, p, p + width, (byte) 30);
            }
            if (i >= tails) continue;
            for (int d = detached ? 5 : 3; d <= 13; d++) {
                int p = (rule + direction * d) * W + left;
                Arrays.fill(image, p, p + width, (byte) 30);
            }
        }
        var budget = budgeted ? new FaintQuarterRestInk.Budget(500_000, 500_000) : null;
        return PrintedRestDotEvidence.augmentationDots(image, W, H, staff, 82,
                new MeasureRegion(0, 1, 0, 1), List.of(), 0, budget).size();
    }

    @Test public void twoCutStrokesCannotDoubleDotARest() {
        for (int direction : new int[]{-1, 1}) for (boolean budget : new boolean[]{true, false}) {
            assertEquals(0, dots(direction, 2, 4, false, budget));
            assertEquals(1, dots(direction, 1, 4, false, budget));
        }
    }

    @Test public void touchingRuleAndDetachedInkDoNotCancelRealDots() {
        for (int direction : new int[]{-1, 1}) for (boolean budget : new boolean[]{true, false}) {
            assertEquals(2, dots(direction, 0, 6, false, budget));
            assertEquals(2, dots(direction, 2, 6, true, budget));
        }
    }

    @Test public void shortBudgetRefusesAtTheSamePixelWithOrWithoutParentCallbacks() {
        var staff = new SixteenthRestDetector.Staff(24, 104, 20, 0, 1);
        byte[] image = new byte[W * H];
        // The crop spans x=84..130 and y=45..63. Stop halfway through the first rule row.
        int pixels = 47 * 19;
        long limit = 1 + 2 * (pixels + 1) + 3 + W / 2;
        long[] callbacks = {0};
        for (var budget : List.of(new FaintQuarterRestInk.Budget(limit, 500_000),
                new FaintQuarterRestInk.Budget(limit, 500_000, (work, bytes) -> callbacks[0]++))) {
            try {
                PrintedRestDotEvidence.augmentationDots(image, W, H, staff, 82,
                        new MeasureRegion(0, 1, 0, 1), List.of(), 0, budget);
                fail("The first rule row must exhaust the local budget");
            } catch (FaintQuarterRestInk.Refusal expected) {
                assertTrue(budget.exhausted);
                assertEquals(limit, budget.workUsed);
                assertEquals(2 * (32 + 8 * pixels), budget.bytesUsed);
            }
        }
        assertEquals(1 + 2 + 3 + W / 2, callbacks[0]);
    }
}
