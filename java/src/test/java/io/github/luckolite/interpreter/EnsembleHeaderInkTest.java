// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleHeaderInkTest {
    private static final int W = 120, H = 140;

    private static byte[] paper() {
        byte[] pixels = new byte[W * H];
        Arrays.fill(pixels, (byte) 255);
        return pixels;
    }

    private static void ink(byte[] pixels, int x1, int x2, int y1, int y2) {
        for (int y = y1; y <= y2; y++)
            Arrays.fill(pixels, y * W + x1, y * W + x2 + 1, (byte) 0);
    }

    @Test public void openHeadNeedsBothCounterAndShaft() {
        var pixels = paper();
        ink(pixels, 50, 54, 37, 49);
        ink(pixels, 72, 76, 37, 49);
        ink(pixels, 50, 76, 47, 50);
        assertFalse(OmrMeasurePostProcessor.openHeadAboveShaft(pixels, W, H, 50, 30, 20));
        ink(pixels, 50, 51, 49, 109);
        assertTrue(OmrMeasurePostProcessor.openHeadAboveShaft(pixels, W, H, 50, 30, 20));
        ink(pixels, 55, 71, 37, 48);
        assertFalse(OmrMeasurePostProcessor.openHeadAboveShaft(pixels, W, H, 50, 30, 20));
    }

    @Test public void continuousRuleWinsOverAnAdjacentHead() {
        var pixels = paper();
        ink(pixels, 50, 51, 20, 110);
        ink(pixels, 72, 76, 37, 49);
        assertFalse(OmrMeasurePostProcessor.openHeadAboveShaft(pixels, W, H, 50, 30, 20));
        assertFalse(OmrMeasurePostProcessor.openHeadAboveShaft(pixels, W, H, 110, 30, 20));
    }

    private static void two(byte[] pixels, int y) {
        ink(pixels, 39, 61, y + 2, y + 4);
        ink(pixels, 37, 43, y + 4, y + 14);
        ink(pixels, 57, 63, y + 4, y + 17);
        for (int j = 0; j < 20; j++)
            ink(pixels, 56 - j, 61 - j, y + 16 + j, y + 16 + j);
        ink(pixels, 36, 63, y + 34, y + 37);
    }

    @Test public void bothDigitsMustHaveSeparateCrownsAndWideFeet() {
        var pixels = paper();
        two(pixels, 30);
        assertFalse(MeterChangeDetector.stackedTwos(pixels, W, H, 50, 30, 20));
        two(pixels, 70);
        assertTrue(MeterChangeDetector.stackedTwos(pixels, W, H, 50, 30, 20));
        ink(pixels, 40, 60, 73, 86);
        assertFalse(MeterChangeDetector.stackedTwos(pixels, W, H, 50, 30, 20));
        assertFalse(MeterChangeDetector.stackedTwos(pixels, W, H, 50, 80, 20));
    }
}
