// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class LocalRestBodyTest {
    private static final int W = 90;
    private final byte[] gray = new byte[W * 70];
    private final int[] rows = new int[60];
    private final boolean[] mask = new boolean[60];

    public LocalRestBodyTest() {
        Arrays.fill(gray, (byte) 230);
        for (int y : new int[] {8, 20, 32}) {
            Arrays.fill(mask, y, y + 6, true);
            for (int dy = 0; dy < 3; dy++)
                Arrays.fill(gray, W * (y + dy), W * (y + dy + 1), (byte) 30);
        }
        mark(11, 43, 55);
        mark(23, 39, 51);
        mark(35, 41, 44);
    }

    private void mark(int y, int x0, int x1) {
        Arrays.fill(gray, W * y + x0, W * y + x1, (byte) 55);
    }

    private int start() {
        return SixteenthRestDetector.localRestBody(gray, W, 37, 55, 0, mask, rows, 7, 43, 12);
    }

    @Test public void preservesRulesAndRecoversTwoMaskedBulbs() {
        assertEquals(11, start());
        assertTrue(mask[10]);
        assertTrue(mask[21]);
        assertFalse(mask[11]);
        assertEquals(12, rows[11]);
        assertEquals(12, rows[23]);
    }

    @Test public void longInkOnEitherSideStillBelongsToTheRule() {
        mark(11, 25, 37);
        mark(23, 56, 68);
        assertEquals(7, start());
        assertTrue(mask[11]);
        assertTrue(mask[23]);
    }

    @Test public void oneBroadMarkAndNarrowShaftAreInsufficient() {
        Arrays.fill(gray, 23 * W, 24 * W, (byte) 240);
        mark(23, 40, 43);
        assertEquals(7, start());
    }

    @Test public void clippedMarginsKeepTheOriginalCandidate() {
        assertEquals(7, SixteenthRestDetector.localRestBody(gray, W, 3, 21, 0, mask, rows, 7, 43, 12));
        assertEquals(7, SixteenthRestDetector.localRestBody(gray, W, 68, 84, 0, mask, rows, 7, 43, 12));
        assertTrue(mask[11]);
    }
}
