// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleHeaderTest {
    @Test public void requireBothOpenDigits() {
        byte[] ink = new byte[60 * 100];
        Arrays.fill(ink, (byte) 255);
        for (int y = 10; y < 90; y++)
            Arrays.fill(ink, y * 60 + 29, y * 60 + 33, (byte) 0);
        assertFalse(OmrMeasurePostProcessor.stackedOpenFours(ink, 60, 100, 30, 10, 20));
        for (int half = 0; half < 2; half++) {
            for (int y = 10 + half * 40; y < 50 + half * 40; y++) {
                int x = y % 40 < 10 ? 34 : 24;
                Arrays.fill(ink, y * 60 + x, y * 60 + x + 6, (byte) 0);
            }
            assertEquals(half == 1, OmrMeasurePostProcessor.stackedOpenFours(ink, 60, 100, 30, 10, 20));
        }
        assertFalse(OmrMeasurePostProcessor.stackedOpenFours(ink, 60, 100, 30, 21, 20));
    }
}
