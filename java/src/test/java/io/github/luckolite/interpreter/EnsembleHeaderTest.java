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

    @Test public void clefCutNeedsInkOnBothSidesAndNoAttackOrPrintedBar() {
        byte[] labels = new byte[120 * 100];
        for (int y = 20; y < 60; y++)
            Arrays.fill(labels, y * 120 + 24, y * 120 + 49, (byte) 3);
        assertFalse(header(labels));
        for (int y = 20; y < 60; y++)
            Arrays.fill(labels, y * 120 + 51, y * 120 + 65, (byte) 3);
        assertTrue(header(labels));
        labels[32 * 120 + 61] = 2;
        assertFalse(header(labels));
        labels[32 * 120 + 61] = 3;
        for (int y = 20; y <= 60; y++) labels[y * 120 + 45] = 1;
        assertFalse(header(labels));
    }

    private static boolean header(byte[] labels) {
        return OmrMeasurePostProcessor.headerAcrossCut(labels, 120, 100, 12, 45, 20, 60, 10);
    }
}
