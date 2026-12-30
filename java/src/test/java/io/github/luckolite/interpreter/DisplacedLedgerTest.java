// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class DisplacedLedgerTest {
    private static final int W = 320, H = 300, X = 160, Y = 102, GAP = 16;

    private static byte[] ink(float slope, int lines, int reach, boolean stem) {
        byte[] image = new byte[W * H];
        Arrays.fill(image, (byte)255);
        for (int x = 10; x < W - 10; x++) {
            for (int i = 0; i < lines; i++) {
                int row = Y + 20 + GAP * i + Math.round(slope * (x - X));
                for (int d = -1; d <= 1; d++) image[(row + d) * W + x] = 0;
            }
        }
        for (int row = Y - 1; row <= Y + 1; row++)
            Arrays.fill(image, row * W + X - reach, row * W + X + reach + 1, (byte)0);
        if (stem) for (int y = Y; y <= Y + 49; y++) image[y * W + X - 11] = 0;
        return image;
    }

    private static boolean reads(byte[] a, byte[] b) {
        return StaffLocalRules.firstLedgerAbove(a, b, W, H, X, Y, X - 11, X + 11, Y + 110, GAP);
    }

    @Test public void bothTiltsRecoverTheFirstLedger() {
        for (float slope : new float[]{-.078f, .078f}) {
            var a = ink(slope, 5, 18, true);
            assertTrue(reads(a, a.clone()));
        }
    }

    @Test public void interruptedRailsAndMissingShaftCannotMoveThePitch() {
        var a = ink(.078f, 5, 18, true);
        assertFalse(reads(a, ink(.078f, 4, 18, true)));
        assertFalse(reads(a, ink(.078f, 5, 18, false)));
        assertFalse(reads(a, ink(.078f, 5, 32, true)));
        assertFalse(reads(a, ink(-.078f, 5, 18, true)));
        assertFalse(reads(a, a));
    }
}
