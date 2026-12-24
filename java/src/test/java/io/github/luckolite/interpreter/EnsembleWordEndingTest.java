// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleWordEndingTest {
    private static boolean ending(int letters, boolean period, int rise) {
        byte[] gray = new byte[240 * 120];
        Arrays.fill(gray, (byte) 255);
        for (int i = 0; i < letters; i++) {
            int x = 144 - i * 21;
            int base = 65 - rise * i;
            for (int y = base - 18; y < base; y++)
                Arrays.fill(gray, y * 240 + x, y * 240 + x + 15, (byte) 0);
        }
        if (period) for (int y = 59; y < 65; y++) Arrays.fill(gray, y * 240 + 169, y * 240 + 176, (byte) 0);
        return new EnsembleRestInk.Raster(gray, 240, 120).wordEnding(150, 60, 18);
    }

    @Test public void requireLettersOnBaselineAndPeriod() {
        assertTrue(ending(4, true, 0));
        assertFalse(ending(3, true, 0));
        assertFalse(ending(4, false, 0));
        assertFalse(ending(4, true, 3));
    }
}
