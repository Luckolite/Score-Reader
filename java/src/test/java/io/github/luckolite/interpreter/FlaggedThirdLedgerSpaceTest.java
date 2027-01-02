// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import org.junit.Test;

public final class FlaggedThirdLedgerSpaceTest {
    private static final int W = 240, H = 230, GAP = 19, X = 116, Y = 171, BOTTOM = 104;
    private static final int SHAFT = X + 9, TIP = Y - 108;
    private static final int[] BOX = {X - 10, X + 10, Y - 10, Y + 10};
    private static final byte[] LABELS = new byte[W * H];

    @Test
    public void pairedFlagAndThirdLedgerSpaceEstablishTheLowEighth() {
        assertEquals(1, flags(page(253, 3, 1), page(225, 3, 1)));
    }

    @Test
    public void absentFlagMissingLedgerOrFourthLedgerVetoTheSpace() {
        var gray = page(253, 3, 1);
        var raw = page(225, 3, 1);
        assertEquals(0, flags(gray, page(225, 3, 0)));
        assertEquals(0, flags(page(253, 2, 1), raw));
        assertEquals(0, flags(gray, page(225, 4, 1)));
    }

    @Test
    public void onlyARootPairInBothPlanesRetainsASixteenth() {
        assertEquals(2, flags(pairedPage(253, 2), pairedPage(225, 2)));
        assertEquals(1, flags(pairedPage(253, 2), pairedPage(225, 1)));
        assertEquals(1, flags(pairedPage(253, 1), pairedPage(225, 2)));
    }

    private static int flags(byte[] gray, byte[] raw) {
        return FloatingTremoloPairs.flaggedThirdLedgerInkCount(LABELS, gray, raw, W, H, BOX, X, Y, BOTTOM, GAP);
    }

    private static byte[] page(int paper, int ledgers, int flags) {
        return page(paper, ledgers, flags, 35, 14, 13, 1);
    }

    private static byte[] pairedPage(int paper, int flags) {
        return page(paper, 3, flags, 26, 17, 10, 4);
    }

    private static byte[] page(
            int paper, int ledgers, int flags, int span, int spacing, int bulge, int weight) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) paper);
        for (int row = TIP; row <= Y; row++) {
            ink[row * W + SHAFT] = 35;
            ink[row * W + SHAFT + 1] = 35;
        }
        for (int i = 1; i <= ledgers; i++) {
            int at = (BOTTOM + i * GAP) * W + X;
            Arrays.fill(ink, at - 15, at + 16, (byte) 38);
            Arrays.fill(ink, at - 15 + W, at + 16 + W, (byte) 38);
        }
        for (int dy = -10; dy <= 10; dy++)
            for (int dx = -11; dx <= 11; dx++)
                if (dx * dx / 116f + dy * dy / 92f <= 1) ink[(Y + dy) * W + X + dx] = 32;
        for (int flag = 0; flag < flags; flag++) {
            for (int i = 0; i < span; i++) {
                int side = 1 + Math.round(bulge * (float) Math.sin(i * Math.PI / span));
                int at = (TIP + flag * spacing + i) * W + SHAFT + side;
                Arrays.fill(ink, at - weight, at + weight + 1, (byte) 45);
            }
        }
        return ink;
    }
}
