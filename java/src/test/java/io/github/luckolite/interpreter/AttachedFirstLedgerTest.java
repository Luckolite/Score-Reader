// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class AttachedFirstLedgerTest {
    private static final int W = 140, H = 128, X = 60, Y = 74, GAP = 12;
    private static byte[] ledgerBody(int gap) {
        byte[] plane = new byte[W * H];
        Arrays.fill(plane, (byte) 255);
        for (int t = -Math.round(.6f * gap); t <= Math.round(.4f * gap); t++)
            Arrays.fill(plane, (Y + t) * W + X - gap / 2, (Y + t) * W + X + gap / 2, (byte) 0);
        int row = (Y - Math.round(.6f * gap)) * W + X;
        Arrays.fill(plane, row - Math.round(.7f * gap), row + gap + 1, (byte) 0);
        for (int y = Y - 2 * gap; y < Y; y++) plane[y * W + X + gap / 2] = 0;
        return plane;
    }

    private boolean attached(byte[] a, byte[] b, int gap) {
        return LedgerShaftOwnership.attachedFirstLedger(a, b, W, H, X, Y, Y - 1.78f * gap, gap);
    }

    @Test public void firstLedgerOnTopOfBodyAtTwoResolutions() {
        for (int gap : new int[] {9, 14}) {
            byte[] a = ledgerBody(gap);
            assertTrue(attached(a, a.clone(), gap));
            assertFalse(attached(a, a, gap));
        }
    }

    @Test public void throughBodyWingInEitherPlanePreservesSecondLedger() {
        var a = ledgerBody(GAP);
        for (int side : new int[] {-1, 1}) {
            var b = a.clone();
            for (int i = 0; i <= GAP; i++) b[Y * W + X + side * i] = 0;
            assertFalse(attached(a, b, GAP));
            assertFalse(attached(b, a, GAP));
        }
    }

    @Test public void noFirstLedgerWithoutStripeAndShaft() {
        var a = ledgerBody(GAP);
        var b = a.clone();
        for (int y = Y - 2 * GAP; y < Y - GAP; y++) b[y * W + X + GAP / 2] = (byte) 255;
        assertFalse(attached(a, b, GAP));
        b = a.clone();
        int row = (Y - Math.round(.6f * GAP)) * W + X;
        Arrays.fill(b, row + GAP / 2 + 1, row + GAP + 1, (byte) 255);
        assertFalse(attached(a, b, GAP));
        assertFalse(LedgerShaftOwnership.attachedFirstLedger(a, a.clone(), W, H, X, Y, Y - 2 * GAP, GAP));
    }
}
