// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerDotInkTest {
    private final byte[] paper = new byte[400 * 200];
    public LedgerDotInkTest() { Arrays.fill(paper, (byte)234); }

    private void ink(int x, int y, int width, int height) {
        for (int row = y; row < y + height; row++) Arrays.fill(paper, row * 400 + x, row * 400 + x + width, (byte)0);
    }

    @Test public void ledgerAloneOrContinuousExtensionIsNotADot() {
        ink(45, 147, 54, 5);
        assertFalse(LedgerDotInk.dot(paper, 400, 200, 75, 150, 20));
        ink(105, 145, 12, 10);
        assertTrue(LedgerDotInk.dot(paper, 400, 200, 75, 150, 20));
        ink(96, 145, 12, 10);
        assertFalse(LedgerDotInk.dot(paper, 400, 200, 75, 150, 20));
        assertFalse(LedgerDotInk.dot(paper, 400, 200, 380, 150, 20));
    }

    @Test public void bareStemMustTerminateWithoutFlag() {
        ink(83, 85, 4, 65);
        assertTrue(LedgerDotInk.shaft(paper, 400, 200, 75, 150, 20));
        ink(83, 79, 18, 17);
        assertFalse(LedgerDotInk.shaft(paper, 400, 200, 75, 150, 20));
        assertFalse(LedgerDotInk.shaft(paper, 400, 200, 75, 85, 20));
    }
}
