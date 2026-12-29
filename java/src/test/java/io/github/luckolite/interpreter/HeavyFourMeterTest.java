// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import static org.junit.Assert.*;
import org.junit.Test;

/** Artificial dark cores within a blurred, nearly solid numeral silhouette. */
public class HeavyFourMeterTest {
    private static final int W = 84, H = 92, X = 41, TOP = 12, GAP = 16;
    private final byte[] gray = new byte[W * H];

    private void stroke(int y, int start, int end) {
        Arrays.fill(gray, (TOP+y)*W + X+start, (TOP+y)*W + X+end, (byte)18);
    }

    private int read(boolean eight, boolean stemOnly) {
        Arrays.fill(gray, (byte)255);
        for (int y = 0; y < 64; y++) {
            Arrays.fill(gray, (TOP+y)*W + X-9, (TOP+y)*W + X+10, (byte)126);
            int row = y % 32;
            if (y < 32 && stemOnly) {
                stroke(y, 0, 7);
            } else if (y < 32 || !eight) {
                stroke(y, 1, 7);
                if (row < 21) stroke(y, -3-row/3, -3-row/3+4);
                else if (row < 24) stroke(y, -9, 9);
            } else if (row < 3 || row >= 12 && row <= 18 || row > 29) {
                stroke(y, -8, 8);
            } else {
                stroke(y, -9, -5);
                stroke(y, 5, 10);
            }
        }
        return MeterChangeDetector.fourMeterDenominator(
                new MeterChangeDetector.Crop(X-14, TOP-3, X+14, TOP+67, TOP, GAP), gray, W, H);
    }

    @Test public void twoCrossbarsIdentifyFourFour() { assertEquals(4, read(false, false)); }
    @Test public void roundedLowerCountersIdentifyFourEight() { assertEquals(8, read(true, false)); }
    @Test public void aSingleStemCannotOverruleOneFour() { assertEquals(0, read(false, true)); }
}
