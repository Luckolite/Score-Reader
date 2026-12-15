// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class FadedNaturalTest {
    private static final int W = 90, H = 110;

    private static void mark(byte[] ink, int x, int y, int w, int h, int value) {
        for (int r = y; r < y + h; r++) Arrays.fill(ink, r * W + x, r * W + x + w, (byte) value);
    }

    private static byte[] sign(boolean sharp) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 225);
        mark(ink, 32, 19, 3, sharp ? 72 : 50, 174);
        mark(ink, 43, sharp ? 19 : 41, 3, sharp ? 72 : 50, 170);
        mark(ink, 31, 41, 16, 8, 75);
        mark(ink, 31, 61, 16, 8, 75);
        return ink;
    }

    private static boolean read(byte[] prepared, byte[] original, boolean onRule) {
        return BeamOccludedNatural.fadedNatural(prepared, original, W, H,
                onRule ? 31 : 30, onRule ? 46 : 47, onRule ? 20 : 29, onRule ? 90 : 81,
                54, 55, 20, onRule);
    }

    @Test public void asymmetricTipsInBothPlanes() {
        assertTrue(read(sign(false), sign(false), false));
        var crossed = sign(false);
        mark(crossed, 0, 53, W, 4, 85);
        assertTrue(read(crossed, crossed.clone(), true));
    }

    @Test public void fourSpineEndsRemainSharp() {
        assertFalse(read(sign(true), sign(true), false));
        assertFalse(read(sign(false), sign(true), true));
    }

    @Test public void missingCounterOrMissingBarIsInconclusive() {
        var ink = sign(false);
        mark(ink, 31, 49, 16, 12, 70);
        assertFalse(read(ink, sign(false), false));
        ink = sign(false);
        mark(ink, 31, 61, 16, 8, 225);
        assertFalse(read(ink, sign(false), true));
    }
}
