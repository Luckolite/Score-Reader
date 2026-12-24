// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ShortOctaveTest {
    private static void box(byte[] g, int x, int y, int w, int h) {
        for (int j = y; j < y+h; j++) Arrays.fill(g, j*500+x, j*500+x+w, (byte)0);
    }

    private static byte[] sample() {
        byte[] g = new byte[500*300];
        Arrays.fill(g, (byte)255);
        box(g, 208, 105, 14, 2);
        box(g, 208, 123, 14, 2);
        box(g, 208, 105, 2, 20);
        box(g, 220, 105, 2, 20);
        for (int i = 0; i < 3; i++) box(g, 246+i*8, 105, 3, 3);
        return g;
    }

    @Test public void requireBothCountersAndShortTerminalHook() {
        byte[] g = sample();
        box(g, 262, 113, 3, 3);
        assertFalse(OctaveSignInk.shortEight(g,500,300,250,120));
        box(g, 208, 114, 14, 2);
        assertTrue(OctaveSignInk.shortEight(g,500,300,250,120));
        box(g, 270, 105, 3, 3);
        assertFalse(OctaveSignInk.shortEight(g,500,300,250,120));
    }

    @Test public void neverConsumeIndependentDot() {
        byte[] g = sample();
        box(g, 208, 114, 14, 2);
        assertFalse(OctaveSignInk.shortEight(g,500,300,250,120));
        box(g, 262, 113, 3, 3);
        box(g, 266, 121, 3, 3);
        assertFalse(OctaveSignInk.shortEight(g,500,300,250,120));
    }
}
