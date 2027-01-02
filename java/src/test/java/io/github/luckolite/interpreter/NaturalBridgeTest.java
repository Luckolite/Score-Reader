// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class NaturalBridgeTest {
    private static final int WIDTH = 28;
    private final byte[] ink = new byte[WIDTH * 42];

    private void band(int start, int end) {
        for (int y = start; y <= end; y++)
            Arrays.fill(ink, y * WIDTH + 8, y * WIDTH + 16, (byte) 3);
    }

    private boolean confirmed() {
        return AccidentalOwnership.joinedNaturalCounter(ink, WIDTH, 8, 15, 10, 28, 12);
    }

    @Test public void requiresTwoBridgesAndAnOpenCounter() {
        band(10, 16);
        assertFalse(confirmed());
        band(20, 28);
        assertTrue(confirmed());
        band(17, 18);
        assertFalse(confirmed());
        band(19, 19);
        assertFalse(confirmed());
    }

    @Test public void rejectsDetachedStrokeAndOverlongBody() {
        band(14, 18);
        band(21, 28);
        assertFalse(confirmed());
        band(10, 13);
        assertTrue(confirmed());
        assertFalse(AccidentalOwnership.joinedNaturalCounter(ink, WIDTH, 8, 15, 10, 36, 12));
    }
}
