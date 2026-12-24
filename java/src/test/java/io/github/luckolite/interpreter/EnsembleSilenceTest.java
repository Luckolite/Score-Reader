// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class EnsembleSilenceTest {
    private static final int W = 96, H = 100;
    private final byte[] gray = new byte[W * H];

    public EnsembleSilenceTest() {
        Arrays.fill(gray, (byte)255);
    }

    private void ink(int x, int y, int width, int height) {
        for (int j = y; j < y + height; j++)
            Arrays.fill(gray, j * W + x, j * W + x + width, (byte)0);
    }

    @Test public void blockHangsFromRuleWithAirBelow() {
        ink(0, 35, W, 3);
        assertFalse(EnsembleSilence.plate(gray, W, H, 40, 20, 16));
        ink(29, 37, 23, 6);
        assertTrue(EnsembleSilence.plate(gray, W, H, 40, 20, 16));
        ink(30, 41, 21, 10);
        assertFalse(EnsembleSilence.plate(gray, W, H, 40, 20, 16));
    }

    @Test public void isolatedDotMustBeSeparatedFromNoteAndRule() {
        ink(50, 48, 5, 5);
        assertTrue(EnsembleSilence.dot(gray, W, H, 32, 50, 16));
        ink(35, 48, 40, 5);
        assertFalse(EnsembleSilence.dot(gray, W, H, 32, 50, 16));
    }

    @Test public void restHookCannotBeAContinuousStem() {
        ink(38, 57, 5, 5);
        ink(41, 44, 5, 5);
        assertFalse(EnsembleSilence.tail(gray, W, H, 40, 20, 16));
        ink(32, 39, 5, 5);
        assertTrue(EnsembleSilence.tail(gray, W, H, 40, 20, 16));
        ink(38, 25, 5, 54);
        assertFalse(EnsembleSilence.tail(gray, W, H, 40, 20, 16));
    }
}
