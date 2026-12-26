// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.*;

public class PolyphonicHalfRestsOwnerTest {
    @Test public void plateInsideHeadOnSupportLineIsNotIndependent() {
        assertTrue(PolyphonicHalfRests.sharesHeadCore(44.4f, 42.2f, 7, 41, 48, 38, 40, 41));
        assertTrue(PolyphonicHalfRests.sharesHeadCore(44, 41, 8, 40, 48, 38, 40, 41));
        assertFalse(PolyphonicHalfRests.sharesHeadCore(44, 35, 8, 40, 48, 38, 40, 41));
        assertFalse(PolyphonicHalfRests.sharesHeadCore(35, 41, 8, 40, 48, 38, 40, 41));
    }

    @Test public void shortThirdRailNeedsTwoBridgesAndSeparateInkBands() {
        byte[] ink = new byte[80 * 80];
        java.util.Arrays.fill(ink, (byte) 245);
        for (int y = 0; y < 3; y++)
            for (int row = 45 - 12 * y; row <= 51 - 12 * y; row++)
                java.util.Arrays.fill(ink, row * 80 + (y == 0 ? 30 : 16), row * 80 + 49, (byte) 10);
        assertTrue(PolyphonicHalfRests.shortThirdRail(ink, 80, 16, 16, 48, 30, 48));
        ink[42 * 80 + 37] = 10;
        assertFalse(PolyphonicHalfRests.shortThirdRail(ink, 80, 16, 16, 48, 30, 48));
        ink[42 * 80 + 37] = (byte) 245;
        java.util.Arrays.fill(ink, 24 * 80 + 16, 24 * 80 + 49, (byte) 245);
        assertFalse(PolyphonicHalfRests.shortThirdRail(ink, 80, 16, 16, 48, 30, 48));
    }

    @Test public void aFlatEdgeNeedsContinuousInkToBelongToTheOval() {
        byte[] ink = new byte[80 * 80];
        java.util.Arrays.fill(ink, (byte) 250);
        for (int y = 27; y <= 31; y++)
            java.util.Arrays.fill(ink, y * 80 + 34, y * 80 + 42, (byte) 50);
        assertTrue(PolyphonicHalfRests.lowerRim(ink, 80, 39, 27, 8, 33, 42, 29, 31));
        assertFalse(PolyphonicHalfRests.lowerRim(ink, 80, 39, 25, 8, 33, 42, 29, 31));
        assertFalse(PolyphonicHalfRests.lowerRim(ink, 80, 32, 27, 8, 33, 42, 29, 31));
        java.util.Arrays.fill(ink, 28 * 80 + 34, 28 * 80 + 42, (byte) 250);
        assertFalse(PolyphonicHalfRests.lowerRim(ink, 80, 39, 27, 8, 33, 42, 29, 31));
    }
}
