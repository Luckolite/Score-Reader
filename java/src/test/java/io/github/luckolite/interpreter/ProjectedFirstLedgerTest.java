// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ProjectedFirstLedgerTest {
    private static byte[] fixture(int paper, int rules, int span) {
        byte[] image = new byte[260 * 220];
        Arrays.fill(image, (byte) paper);
        for (int line = 0; line < rules; line++) {
            for (int y = 127 - 16 * line; y <= 129 - 16 * line; y++)
                Arrays.fill(image, 260 * y + 12, 260 * y + 248, (byte) 25);
        }
        for (int dy = -6; dy <= 6; dy++) {
            int r = Math.abs(dy) <= 1 ? span : 10 - Math.abs(dy) / 2;
            Arrays.fill(image, (144 + dy) * 260 + 130 - r, (144 + dy) * 260 + 131 + r, (byte) 25);
        }
        return image;
    }

    private static boolean measured(byte[] image) {
        return OmrScoreInterpreter.projectedFirstLedger(image, 260, 220, 130, 144, 128, 16);
    }

    @Test public void ledgerRequiresRegisteredRulesOnLightAndDarkPaper() {
        for (int tone : new int[]{245, 120}) {
            assertTrue(measured(fixture(tone, 5, 19)));
            assertFalse(measured(fixture(tone, 2, 19)));
            assertFalse(measured(fixture(tone, 5, 10)));
            assertFalse(measured(fixture(tone, 5, 60)));
        }
    }

    @Test public void rejectsUnilateralAndMisregisteredMarks() {
        byte[] a = fixture(240, 5, 19);
        assertFalse(OmrScoreInterpreter.projectedFirstLedger(a, 260, 220, 130, 144, 120, 16));
        for (int row = 143; row <= 145; row++)
            Arrays.fill(a, row * 260 + 140, row * 260 + 150, (byte) 240);
        assertFalse(measured(a));
        assertFalse(measured(null));
        assertFalse(measured(new byte[1]));
    }
}
