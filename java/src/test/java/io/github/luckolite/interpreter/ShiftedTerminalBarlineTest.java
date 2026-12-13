// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class ShiftedTerminalBarlineTest {
    private static final int WIDTH = 360;
    private static final int HEIGHT = 240;

    @Test
    public void doubleBarlineCanSitOutsideTheDetectedMeasure() {
        assertEquals(List.of(new PrintedBarlineStyles.Style(0, "light-light")), styles(316));
    }

    @Test
    public void shiftedPairNeedsTheStaffToEndThere() {
        assertEquals(List.of(), styles(355));
    }

    private static List<PrintedBarlineStyles.Style> styles(int staffEnd) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[] {30, 140}) {
            for (int line = 0; line < 5; line++) {
                int row = (top + line * 15) * WIDTH;
                Arrays.fill(gray, row + 20, row + staffEnd + 1, (byte) 0);
            }
            for (int y = top; y <= top + 60; y++) {
                int row = y * WIDTH;
                Arrays.fill(gray, row + 307, row + 309, (byte) 0);
                Arrays.fill(gray, row + 315, row + 317, (byte) 0);
            }
        }
        var measure = new MeasureRegion(.055f, 300f / WIDTH, .08f, .92f);
        return PrintedBarlineStyles.capture(gray, gray.clone(), WIDTH, HEIGHT, List.of(measure), List.of());
    }
}
