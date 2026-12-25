// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpposedOpenDyadsTest {
    private static final int W = 300, H = 210;
    private final byte[] pixels = new byte[W * H];
    private final PlayingTechniqueDetector.Staff staff = new PlayingTechniqueDetector.Staff(64, 128, 16, 0, 1);
    private final MeasureRegion bar = new MeasureRegion(.10f, .88f, 0, 1);

    public OpposedOpenDyadsTest() {
        Arrays.fill(pixels, (byte)230);
    }

    private void draw(int x, int y, int width, int height, int value) {
        for (int j = y; j < y + height; j++)
            Arrays.fill(pixels, j * W + x, j * W + x + width, (byte)value);
    }

    private void shell(int y) {
        draw(70, y - 6, 30, 13, 20);
        draw(74, y - 2, 22, 5, 230);
        draw(112, y - 4, 10, 9, 20);
    }

    @Test public void heldPairRequiresBothStemsAndBothDots() {
        shell(80);
        shell(112);
        draw(96, 38, 4, 42, 20);
        assertTrue(OpposedOpenDyads.find(pixels, pixels, W, H, staff, bar).isEmpty());
        draw(96, 112, 4, 42, 20);
        assertEquals(2, OpposedOpenDyads.find(pixels, pixels, W, H, staff, bar).size());
        var source = pixels.clone();
        draw(112, 108, 10, 9, 230);
        assertTrue(OpposedOpenDyads.find(pixels, source, W, H, staff, bar).isEmpty());
        assertTrue(OpposedOpenDyads.find(source, pixels, W, H, staff, bar).isEmpty());
    }

    @Test public void filledColumnRequiresIndependentUpperAndLowerHeads() {
        draw(78, 38, 3, 42, 20);
        draw(84, 112, 3, 42, 20);
        draw(80, 105, 16, 14, 20);
        assertFalse(OpposedOpenDyads.column(pixels, W, H, 88, 112, 82, 80, 16));
        draw(74, 73, 16, 14, 20);
        assertTrue(OpposedOpenDyads.column(pixels, W, H, 88, 112, 82, 80, 16));
        assertFalse(OpposedOpenDyads.column(pixels, W, H, 88, 112, 82, 12, 16));
    }
    @Test public void shortRestBendsNeedRepeatedTallAndThinRunsOnMultipleRows() {
        for (int x : new int[]{80, 164}) {
            draw(x, 70, 11, 6, 20);
            draw(x + 30, 70, 11, 6, 20);
            draw(x + 18, 70, 2, 1, 20);
        }
        assertTrue(OpposedOpenDyads.bends(pixels, W, 100, 75, 16, 270).isEmpty());
        draw(98, 72, 2, 4, 20);
        draw(182, 72, 2, 4, 20);
        assertEquals(2, OpposedOpenDyads.bends(pixels, W, 100, 75, 16, 270).size());
        draw(182, 70, 2, 6, 230);
        assertEquals(1, OpposedOpenDyads.bends(pixels, W, 100, 75, 16, 270).size());
    }
}
