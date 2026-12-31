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

    private static byte[] inclinedStaff(int lines) {
        byte[] ink = new byte[260 * 220];
        Arrays.fill(ink, (byte) 235);
        for (int x = 8; x < 252; ++x)
            for (int line = 0; line < lines; ++line) {
                int y = 144 - line * 16 + Math.round(.15f * (x - 130));
                for (int dy = -1; dy <= 1; ++dy) ink[(y + dy) * 260 + x] = 22;
            }
        return ink;
    }

    private static boolean supported(byte[] gray, byte[] raw, float y) {
        return OmrScoreInterpreter.supportedProjectedInterior(gray, raw, 260, 220,
                130, y, 120, 140, 144, 16, .15f);
    }

    @Test public void inclinedInteriorNeedsMatchingRulesInBothPlanes() {
        byte[] ink = inclinedStaff(5), other = ink.clone();
        for (int step : new int[]{2, 8, 9}) assertTrue(supported(ink, other, 144 - step * 8));
        assertFalse(supported(ink, inclinedStaff(2), 80));
        assertFalse(supported(ink, ink, 80));
        assertFalse(supported(ink, other, 64));
        assertFalse(supported(ink, other, 76));
    }
}
