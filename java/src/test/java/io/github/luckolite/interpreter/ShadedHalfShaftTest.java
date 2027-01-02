// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class ShadedHalfShaftTest {
    private static final int W = 140, H = 180, X = 66, Y = 60, G = 20;
    private final byte[] prepared = new byte[W * H], raw = new byte[W * H];

    public ShadedHalfShaftTest() {
        Arrays.fill(prepared, (byte) 255);
        Arrays.fill(raw, (byte) 167);
        for (int y = Y; y <= Y + 76; y++)
            for (int x = X - 13; x <= X - 11; x++) prepared[y * W + x] = raw[y * W + x] = 45;
        for (int y = Y + 77; y <= Y + 96; y++) raw[y * W + X - 12] = (byte) 145;
    }

    private boolean matches() {
        return UpperLedgerEvidence.shadedHalfShaft(prepared, raw, W, H, X, Y, G,
                new int[]{X - 12, Y + 76, 1}, new int[]{X - 12, Y + 96, 1});
    }

    @Test public void paperBridgeRestoresCorrectEnd() {
        assertTrue(matches());
        for (int y = Y + 77; y <= Y + 96; y++) raw[y * W + X - 12] = 55;
        assertFalse(matches());
    }

    @Test public void oppositeStemVetoesBridge() {
        for (int y = Y - 48; y <= Y; y++)
            for (int x = X + 11; x <= X + 13; x++) raw[y * W + x] = 0;
        assertFalse(matches());
    }

    @Test public void filledHeadStillFailsRequiredPocketProof() {
        for (int y = Y - 11; y <= Y + 11; y++)
            for (int x = X - 20; x <= X + 20; x++) prepared[y * W + x] = raw[y * W + x] = 0;
        assertFalse(WholeHeadPocketEvidence.dividedHalf(prepared,raw,W,H,X,Y,G));
    }

    @Test public void shadedLedgerNeedsBothDiagonalOpeningsOnBothPlanes() {
        for (byte[] plane : new byte[][]{prepared, raw}) {
            for (int dy = -10; dy <= 10; dy++) {
                int reach = Math.abs(dy) <= 1 ? 21 : 12;
                int center = (Y + dy) * W + X;
                Arrays.fill(plane, center - reach, center + reach + 1, (byte) 32);
            }
            for (int sign : new int[]{-1, 1}) {
                int center = (Y - 6 * sign) * W + X + 6 * sign;
                for (int dy = -1; dy <= 1; dy++)
                    Arrays.fill(plane, center + dy * W - 1, center + dy * W + 2,
                            (byte) (plane == prepared ? 130 : 75));
            }
        }
        assertTrue(WholeHeadPocketEvidence.shadedLedgerHalf(prepared, raw, W, H, X, Y, G));
        assertFalse(WholeHeadPocketEvidence.shadedLedgerHalf(prepared, prepared, W, H, X, Y, G));
        byte[] noLedger = prepared.clone();
        for (int row = Y - 8; row <= Y + 8; row++) noLedger[row * W + X + 16] = (byte) 245;
        assertFalse(WholeHeadPocketEvidence.shadedLedgerHalf(noLedger, raw, W, H, X, Y, G));
        for (int dy = -7; dy <= -5; dy++) {
            int center = (Y + dy) * W + X + 6;
            Arrays.fill(raw, center - 1, center + 2, (byte) 32);
        }
        assertFalse(WholeHeadPocketEvidence.shadedLedgerHalf(prepared, raw, W, H, X, Y, G));
    }
}
