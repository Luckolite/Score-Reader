// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import org.junit.Test;

public final class DistantLedgerTest {
    private static final int WIDTH = 100, HEIGHT = 210;

    private static byte[] column(int count, int missing, boolean extended) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int i = 0; i < count; i++) {
            if (i == missing) continue;
            int r = i == 0 && extended ? 23 : 11;
            int center = (26 + 11 * i) * WIDTH + 50;
            Arrays.fill(ink, center - r, center + r + 1, (byte) 0);
        }
        for (int y = 22; y <= 30; y++)
            Arrays.fill(ink, y * WIDTH + 44, y * WIDTH + 57, (byte) 0);
        return ink;
    }

    private static boolean found(byte[] ink, int count) {
        return LedgerPitchCorrection.distantUpperLine(ink, WIDTH, HEIGHT, 50, 26,
                26 + 11 * count + 4 * 11.6f, 11.6f, 7 + 2 * count);
    }

    @Test public void shortRulesAnchorRemoteHeadDespiteAccumulatedGapError() {
        for (int count : new int[] {5, 7, 8}) {
            assertTrue(found(column(count, -1, false), count));
            assertFalse(found(column(count, 0, false), count));
            assertFalse(found(column(count, count - 1, false), count));
            assertFalse(found(column(count, 2, false), count));
            assertFalse(found(column(count, -1, true), count));
        }
    }
}
