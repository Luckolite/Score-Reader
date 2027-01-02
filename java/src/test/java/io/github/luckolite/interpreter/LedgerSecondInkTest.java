// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerSecondInkTest {
    private static final int W = 120, H = 150;

    private static byte[] page(boolean shaft, boolean body) {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int x = 20; x < 90; x++) gray[90 * W + x] = 0;
        if (shaft) for (int y = 20; y < 84; y++) gray[y * W + 51] = 0;
        if (body) for (int y = 94; y < 108; y++) Arrays.fill(gray, y * W + 57, y * W + 69, (byte) 0);
        return gray;
    }

    @Test public void outerInkAndUpstemCanCompleteTheSeed() {
        assertTrue(LedgerHeadRecovery.ledgerSecondInk(page(true, true), W, H, 40, 80, 58, 96, 20));
    }

    @Test public void ledgerAloneCannotConfirmAHead() {
        assertFalse(LedgerHeadRecovery.ledgerSecondInk(page(true, false), W, H, 40, 80, 58, 96, 20));
        assertFalse(LedgerHeadRecovery.ledgerSecondInk(page(false, true), W, H, 40, 80, 58, 96, 20));
        assertFalse(LedgerHeadRecovery.ledgerSecondInk(page(true, true), W, H, 40, 80, 58, 140, 20));
    }
}
