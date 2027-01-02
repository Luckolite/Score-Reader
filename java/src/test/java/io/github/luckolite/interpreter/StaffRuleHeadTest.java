// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class StaffRuleHeadTest {
    private static final int W = 96, H = 96;

    @Test public void rulesMustSupplyBothPeaksOfASingleDenseOval() {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int y = 32; y <= 62; y++)
            Arrays.fill(ink, y * W + 36, y * W + 59, (byte) 20);
        Arrays.fill(ink, 36 * W, 39 * W, (byte) 20);
        assertFalse(StackedHeadSplitting.ruledOval(ink,W,H,34,61,32,62,47,18));
        Arrays.fill(ink, 56 * W, 59 * W, (byte) 20);
        assertTrue(StackedHeadSplitting.ruledOval(ink,W,H,34,61,32,62,47,18));
        // Preserve a real neck between adjacent heads.
        Arrays.fill(ink, 47 * W + 36, 47 * W + 50, (byte) 255);
        assertFalse(StackedHeadSplitting.ruledOval(ink,W,H,34,61,32,62,47,18));
    }

    @Test public void aBarEdgeSpeckMustTaperIntoARuleWithoutAStem() {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int y = 0; y < 10; y++)
            Arrays.fill(ink,(40+y)*W+48-y,(40+y)*W+49+y,(byte)20);
        assertFalse(SingleStaffRecovery.ruleTaper(ink,W,H,48,48,20));
        Arrays.fill(ink,50*W,54*W,(byte)20);
        assertTrue(SingleStaffRecovery.ruleTaper(ink,W,H,48,48,20));
        for (int y=52;y<70;y++) ink[y*W+40]=0;
        assertFalse(SingleStaffRecovery.ruleTaper(ink,W,H,48,48,20));
    }
}
