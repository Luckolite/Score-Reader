// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class TwinFlagContrastTest {
    private static boolean contrast(int sign, int waist, int second, int count) {
        byte[] ink = new byte[40 * 40];
        Arrays.fill(ink, (byte) 255);
        for (int c = 2; c < 2 + count; c++) {
            int at = (20 + sign * c) * 40 + 12 + c;
            ink[at] = (byte) 130;
            ink[at + 2 * sign * 40] = 16;
            ink[at + 4 * sign * 40] = (byte) waist;
            ink[at + 7 * sign * 40] = (byte) second;
        }
        return PairedTremoloInk.doubleHook(ink, 40, 40, new PairedTremoloInk.Stem(12, 20 + sign * 18, 20),
                6.5f, sign, 2);
    }

    private static byte[] printedThirdFlag(boolean returns, int markInk) {
        int width = 96;
        byte[] ink = new byte[width * width];
        Arrays.fill(ink, (byte) 255);
        for (int y = 18; y <= 58; y++) ink[y * width + 30] = 20;
        for (int c = 3; c <= 8; c++)
            for (int step : new int[] {3, 11, 19})
                ink[(18 + c + step) * width + 30 + c] = 20;
        if (returns)
            for (int y = 32; y <= 52; y++) ink[y * width + 39] = 100;
        ink[54 * width + 39] = (byte) markInk;
        return ink;
    }

    @Test public void tinyPaleMarkNeedsAReturnOnBothPlanesAndCannotEraseAClearDot() {
        var flags = printedThirdFlag(true, 145);
        var separated = printedThirdFlag(false, 145);
        var printedDot = printedThirdFlag(true, 85);
        assertTrue(PairedTremoloInk.thirdFlagReturnOwns(flags, flags, 96, 96, 24, 58, 39, 54, 10));
        assertFalse(PairedTremoloInk.thirdFlagReturnOwns(flags, separated, 96, 96, 24, 58, 39, 54, 10));
        assertFalse(PairedTremoloInk.thirdFlagReturnOwns(flags, printedDot, 96, 96, 24, 58, 39, 54, 10));
        assertFalse(PairedTremoloInk.thirdFlagReturnOwns(flags, flags, 96, 96, 0, 58, 15, 54, 10));
    }

    @Test public void shadedTwinHooksNeedTwoSeparateDarkBands() {
        for (int sign : new int[] {-1, 1}) {
            assertTrue(contrast(sign, 142, 10, 3));
            assertFalse(contrast(sign, 55, 10, 3));
            assertFalse(contrast(sign, 142, 112, 3));
            assertFalse(contrast(sign, 142, 10, 1));
        }
    }
}
