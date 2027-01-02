// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class JoinedHalfSecondTest {
    @Test public void downshaftRequiresFullReachAndEmptyDotSpace() {
        var plane = new byte[120 * 130];
        Arrays.fill(plane, (byte) 255);
        for (int y = 55; y < 101; y++) plane[y * 120 + 61] = (byte) 175;
        assertTrue(LedgerSpaceOwnership.secondDownshaft(plane, 120, 130, 60, 55, 16));
        assertFalse(LedgerSpaceOwnership.secondDownshaft(plane, 120, 130, 70, 55, 16));
        assertFalse(LedgerSpaceOwnership.secondDownshaft(plane, 120, 130, 60, 76, 16));
        var two = plane.clone();
        for (int y = 14; y <= 46; y++) two[y * 120 + 80] = 50;
        assertFalse(LedgerSpaceOwnership.secondDownshaft(two, 120, 130, 60, 55, 16));
        for (int y = 53; y < 57; y++) Arrays.fill(plane, y * 120 + 89, y * 120 + 93, (byte) 25);
        assertFalse(LedgerSpaceOwnership.secondDownshaft(plane, 120, 130, 60, 55, 16));
    }
}
