// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class WholeLedgerSpacingTest {
    private static final int W = 120, H = 160;

    private static byte[] ledgerLines() {
        byte[] page = new byte[W * H];
        Arrays.fill(page, (byte) 255);
        for (int y : new int[]{41, 58, 75, 92})
            for (int row = y - 1; row <= y + 1; row++)
                Arrays.fill(page, row * W + 40, row * W + 81, (byte) 0);
        return page;
    }

    @Test public void countExpandedWholeLedgerThirdFromTheStaff() {
        var page = ledgerLines();
        assertEquals(16, LedgerShaftOwnership.upperWholeLedgerStep(page, W, H, 60, 41, 109, 16));
        assertEquals(14, LedgerShaftOwnership.upperWholeLedgerStep(page, W, H, 60, 59, 109, 16));
    }

    @Test public void refuseSpacesMissingLinesAndLongRules() {
        var page = ledgerLines();
        assertEquals(0, LedgerShaftOwnership.upperWholeLedgerStep(page, W, H, 60, 49, 109, 16));
        Arrays.fill(page, 74 * W, 77 * W, (byte) 255);
        assertEquals(0, LedgerShaftOwnership.upperWholeLedgerStep(page, W, H, 60, 41, 109, 16));
        Arrays.fill(page, 74 * W, 77 * W, (byte) 0);
        assertEquals(0, LedgerShaftOwnership.upperWholeLedgerStep(page, W, H, 60, 41, 109, 16));
    }
}
