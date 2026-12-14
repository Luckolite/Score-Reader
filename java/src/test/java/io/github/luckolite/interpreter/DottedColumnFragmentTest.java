// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.*;

public class DottedColumnFragmentTest {
    private static final int W = 116, H = 132;

    private static byte[] column(int missingDot, int filled) {
        byte[] pixels = new byte[W * H];
        Arrays.fill(pixels, (byte) 245);
        for (int i = 0; i < 3; i++) {
            int center = i == 0 ? 32 : 42 + 20 * i;
            for (int y = -9; y <= 9; y++) {
                for (int x = -11; x <= 11; x++) {
                    double r = (x * x) / 121.0 + (y * y) / 81.0;
                    if (r <= 1 && (r >= .30 || i == filled)) pixels[(center + y) * W + 42 + x] = 0;
                    if (i != missingDot && x * x + y * y <= 20)
                        pixels[(32 + 20 * i + y) * W + 72 + x] = 0;
                }
            }
        }
        return pixels;
    }

    private static boolean proves(byte[] gray, byte[] raw) {
        return SeededWholeHeadRecovery.dottedColumn(gray, raw, W, H, 20, 42, 32);
    }

    @Test public void requiresAllThreeAperturesAndDotsOnBothPlanes() {
        byte[] intact = column(-1, -1);
        assertTrue(proves(intact, intact.clone()));
        assertFalse(proves(intact, intact));
        for (int i = 0; i < 3; i++) {
            assertFalse(proves(column(i, -1), intact));
            assertFalse(proves(intact, column(i, -1)));
            assertFalse(proves(column(-1, i), intact));
            assertFalse(proves(intact, column(-1, i)));
        }
    }

    @Test public void croppedOrInvalidColumnsFailClosed() {
        byte[] intact = column(-1, -1);
        for (float y : new float[] {-1, 110, Float.NaN})
            assertFalse(SeededWholeHeadRecovery.dottedColumn(intact, intact.clone(), W, H, 20, 42, y));
        assertFalse(proves(null, intact));
        assertFalse(proves(intact, new byte[20]));
    }
}
