// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class RegionalOuterRuleTest {
    private static boolean shifted(int direction, int established, int regional) {
        int width = 640, height = 256;
        byte[] gray = new byte[width * height];
        Arrays.fill(gray, (byte) 255);
        int[] rows = new int[5];
        for (int i = 0; i < 5; i++) {
            int y = 80 + i * 16;
            rows[i] = y + direction * 16;
            int span = i == (direction > 0 ? 0 : 4) ? established : width;
            Arrays.fill(gray, width * y, width * y + span, (byte) 0);
        }
        int extra = rows[direction > 0 ? 4 : 0];
        Arrays.fill(gray, width * extra, width * extra + regional, (byte) 0);
        var seed = new RegionalStaffSeeds.Seed(rows[0], rows[4], 16, 0);
        return RegionalStaffConflict.unsupportedAlias(gray, width, height,
                new RegionalStaffSeeds.Evidence(seed, rows, 0), 16, (line, x) -> 80 + line * 16);
    }

    @Test public void shortExtraLineCannotReplaceAnEstablishedOuterRule() {
        assertTrue(shifted(-1, 610, 160));
        assertTrue(shifted(1, 580, 140));
    }

    @Test public void retainCompleteAndAmbiguousAlternatives() {
        assertFalse(shifted(-1, 640, 640));
        assertFalse(shifted(1, 128, 600));
        assertFalse(shifted(-1, 270, 160));
    }
}
