// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class HarmonicSideEvidenceTest {
    @Test public void aStaffLineCanCrossAHollowTouch() {
        for (int radius : new int[] {8, 12, 16}) {
            var ink = diamond(radius);
            assertTrue(ArtificialHarmonics.hollowSides(ink, 96, 96, 48, 48, radius));
        }
    }

    @Test public void aPaperPocketCannotSupplyAMissingInnerEdge() {
        for (int dx : new int[] {-1, 1}) {
            for (int dy : new int[] {-1, 1}) {
                var ink = diamond(12);
                for (int x = 0; x <= 12; x++)
                    for (int y = 0; y <= 12 - x; y++)
                        ink[(48 + y * dy) * 96 + 48 + x * dx] = 0;
                assertFalse(ArtificialHarmonics.hollowSides(ink, 96, 96, 48, 48, 12));
            }
        }
    }

    private static byte[] diamond(int radius) {
        byte[] ink = new byte[96 * 96];
        Arrays.fill(ink, (byte) 255);
        for (int y = -24; y <= 24; y++)
            for (int x = -24; x <= 24; x++)
                if (Math.abs(y) <= 1 || Math.abs(Math.abs(x) + Math.abs(y) - radius) <= 1)
                    ink[(48 + y) * 96 + 48 + x] = 0;
        return ink;
    }
}
