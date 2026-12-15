// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class HookedLedgerPairTest {
    private static final int WIDTH = 240, HEIGHT = 220;
    private final byte[] ink = new byte[WIDTH * HEIGHT];

    public HookedLedgerPairTest() {
        Arrays.fill(ink, (byte) 255);
    }

    private void line(int left, int right, int y, int radius) {
        for (int row = y - radius; row <= y + radius; row++)
            Arrays.fill(ink, row * WIDTH + left, row * WIDTH + right + 1, (byte) 0);
    }

    private boolean hooked() {
        return OmrScoreInterpreter.printedLedgerHook(ink, WIDTH, HEIGHT, 90, 110, 20);
    }

    @Test public void requiresBothLedgersAndPartialThirdRail() {
        line(60, 130, 49, 5);
        line(60, 130, 67, 5);
        line(102, 130, 87, 5);
        line(72, 100, 110, 1);
        assertFalse(hooked());
        line(74, 105, 129, 1);
        assertTrue(hooked());
        line(60, 103, 87, 5);
        assertFalse(hooked());
    }

    @Test public void thinArcCannotStandInForBassBeam() {
        for (int x = 50; x <= 145; x++) line(x, x, 120 + Math.round(.28f * (x - 50)), 1);
        assertFalse(rail(ink));
        var thin = ink.clone();
        for (int x = 50; x <= 145; x++) line(x, x, 120 + Math.round(.28f * (x - 50)), 6);
        assertTrue(rail(ink));
        assertFalse(rail(thin));
    }

    private boolean rail(byte[] raw) {
        return OmrScoreInterpreter.fallingBassRail(ink, raw, WIDTH, HEIGHT, 50, 145, 52, 20);
    }

    @Test public void restNeedsTailAndClearPaperBesideIt() {
        line(78, 97, 106, 4);
        assertFalse(rest());
        line(87, 93, 121, 3);
        assertTrue(rest());
        line(72, 110, 121, 3);
        assertFalse(rest());
    }

    private boolean rest() {
        return OmrScoreInterpreter.raisedHookRest(ink, WIDTH, HEIGHT, 90, 110, 20);
    }
}
