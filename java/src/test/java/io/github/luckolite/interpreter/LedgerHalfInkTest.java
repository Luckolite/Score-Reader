// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LedgerHalfInkTest {
    private static final int W = 160, H = 210;
    private final byte[] ink = new byte[W * H];

    private void octave(boolean solidTop) {
        Arrays.fill(ink, (byte) 245);
        for (int y : new int[]{40, 110})
            for (int dy = -10; dy <= 10; dy++)
                for (int dx = -10; dx <= 10; dx++) {
                    if (dx * dx + dy * dy > 100) continue;
                    if ((!solidTop || y == 110) && (dx + dy) * (dx + dy) / 24.
                            + (dx - dy) * (dx - dy) / 125. < 1) continue;
                    ink[(y + dy) * W + 80 + dx] = 30;
                }
        for (int y = 40; y <= 120; y += 20)
            Arrays.fill(ink, y * W + 62, y * W + 99, (byte) 20);
    }

    private boolean proved() {
        return WholeHeadPocketEvidence.ledgerOctaveInk(ink, W, H, 80, 40, 110, 20);
    }

    @Test public void dividedUpperPocketSurvivesTheCrossingLine() {
        octave(false);
        assertTrue(proved());
    }

    @Test public void requiresAllInterveningLedgers() {
        octave(false);
        Arrays.fill(ink, 80 * W, 81 * W, (byte) 245);
        assertFalse(proved());
    }

    @Test public void filledUpperHeadIsNotAHalf() {
        octave(true);
        assertFalse(proved());
    }

    @Test public void adjacentLetterLeavesPaperBetweenItsCurlAndTheStem() {
        Arrays.fill(ink, (byte) 245);
        for (int y = 120; y <= 160; y++) {
            ink[y * W + 50] = 20;
            ink[y * W + 51] = 20;
            ink[y * W + 54] = 20;
        }
        assertTrue(OmrScoreInterpreter.clearDownstemFlank(ink, W, H, 50, 160, 20));
        Arrays.fill(ink, 158 * W + 50, 158 * W + 56, (byte) 20);
        assertFalse(OmrScoreInterpreter.clearDownstemFlank(ink, W, H, 50, 160, 20));
    }
}
