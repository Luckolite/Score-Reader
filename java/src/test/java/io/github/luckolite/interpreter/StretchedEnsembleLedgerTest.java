// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class StretchedEnsembleLedgerTest {
    private static final int W = 240, H = 180;

    private static byte[] page(boolean stem, boolean shortRule) {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte) 255);
        for (int y = 44; y <= 108; y += 16)
            Arrays.fill(g, y * W, y * W + W, (byte) 0);
        if (stem) for (int y = 74; y <= 137; y++)
            Arrays.fill(g, y * W + 128, y * W + 130, (byte) 0);
        for (int y = 130; y <= 144; y++) Arrays.fill(g, y * W + 111, y * W + 130, (byte) 0);
        if (shortRule) for (int y = 125; y <= 127; y++) Arrays.fill(g, y * W + 104, y * W + 137, (byte) 0);
        return g;
    }

    private static boolean owns(byte[] g) {
        return LedgerShaftOwnership.stretchedEnsembleLedger(g, W, H, 120, 137, 16);
    }

    @Test public void measuredFirstSpaceNeedsACompleteLedgerAndAnUpstem() {
        assertTrue(owns(page(true, true)));
        assertFalse(owns(page(false, true)));
        assertFalse(owns(page(true, false)));
    }

    @Test public void anAdditionalStaffRuleOrHeadOnAnotherLedgerMustNotMatch() {
        var continuous = page(true, true);
        for (int y = 125; y <= 127; y++) Arrays.fill(continuous, y * W, y * W + W, (byte) 0);
        assertFalse(owns(continuous));
        var lower = page(true, true);
        Arrays.fill(lower, 137 * W + 104, 137 * W + 137, (byte) 0);
        assertFalse(owns(lower));
    }

    @Test public void pitchCorrectionRequiresTwoExposuresOfTheFirstLedger() {
        var ink = page(true, true);
        assertTrue(LedgerShaftOwnership.firstLedgerSpace(3, ink, ink.clone(), W, H, 120, 137, 108, 16));
        assertFalse(LedgerShaftOwnership.firstLedgerSpace(3, ink, ink, W, H, 120, 137, 108, 16));
        assertFalse(LedgerShaftOwnership.firstLedgerSpace(3, ink, page(true, false), W, H, 120, 137, 108, 16));
        assertFalse(LedgerShaftOwnership.firstLedgerSpace(2, ink, ink.clone(), W, H, 120, 137, 108, 16));
        var second = ink.clone();
        for (int y = 136; y <= 139; y++) Arrays.fill(second, y * W + 104, y * W + 137, (byte) 0);
        assertFalse(LedgerShaftOwnership.firstLedgerSpace(3, ink, second, W, H, 120, 137, 108, 16));
    }
}
