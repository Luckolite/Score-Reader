// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class PartialBeamInkTest {
    @Test public void separatesHookFromContinuousSecondRailAndDetachedInk() {
        for (boolean forward : new boolean[]{true, false}) {
            byte[] ink = new byte[200 * 180];
            Arrays.fill(ink, (byte) 255);
            int rail = forward ? 43 : 58, hook = forward ? 61 : 72;
            for (int dx = 0; dx <= 44; dx++) {
                int x = 100 + (forward ? dx : -dx);
                for (int y = -4; y <= 4; y++) {
                    ink[(rail + y) * 200 + x] = 0;
                    if (dx <= 22) ink[(hook + y) * 200 + x] = 0;
                }
            }
            assertFalse(proves(ink, forward));
            for (int y = rail; y <= 120; y++) ink[y * 200 + 100] = 0;
            assertTrue(proves(ink, forward));
            for (int dx = 23; dx <= 44; dx++)
                for (int y = -4; y <= 4; y++) ink[(hook + y) * 200 + 100 + (forward ? dx : -dx)] = 0;
            assertFalse(proves(ink, forward));
        }
    }

    private static boolean proves(byte[] ink, boolean forward) {
        return WrittenAccidentalSelection.partialBeamInk(ink, 200, 180, 89, 120, 60, 20, forward);
    }
}
