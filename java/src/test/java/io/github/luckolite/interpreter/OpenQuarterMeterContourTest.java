// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OpenQuarterMeterContourTest {
    private static final int WIDTH = 26;
    private static final int HEIGHT = 44;
    private static final MeterChangeDetector.Crop METER =
            new MeterChangeDetector.Crop(0, 0, WIDTH, HEIGHT, 0, 10);

    @Test public void requiresBothSeparatedStrokesUnderAStraightOne() {
        assertTrue(OpenQuarterMeterContour.proves(glyphs(true, true), WIDTH, METER));
        assertFalse(OpenQuarterMeterContour.proves(glyphs(false, true), WIDTH, METER));
        assertFalse(OpenQuarterMeterContour.proves(glyphs(true, false), WIDTH, METER));
    }

    private static byte[] glyphs(boolean rightStroke, boolean straightOne) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        for (int y = 0; y <= 40; y += 10) ink(gray, y, 0, WIDTH);
        for (int y = 2; y < 19; y++) {
            int left = !straightOne && y < 10 ? 5 : 14;
            ink(gray, y, left, left + 4);
        }
        for (int y = 22; y <= 28; y++) {
            int left = 11 - (y - 22) / 2;
            ink(gray, y, left, left + 3);
        }
        for (int y = 32; y <= 38; y++) {
            int left = 7 - (y - 32) / 2;
            ink(gray, y, left, left + 3);
            if (rightStroke) ink(gray, y, 15, 17);
        }
        return gray;
    }

    private static void ink(byte[] gray, int y, int first, int end) {
        Arrays.fill(gray, y * WIDTH + first, y * WIDTH + end, (byte) 0);
    }
}
