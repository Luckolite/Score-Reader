// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import org.junit.Test;

public class HangingPlateFringeTest {
    private static final int HEIGHT = 158;
    private static final int STAFF_TOP = 40;
    private static final int RULE = 60;
    private static final int GAP = 20;
    private static final int BAND_TOP = STAFF_TOP + 5;

    @Test
    public void insetCornerWithAStraightOppositeSideSurvivesPixelTranslation() {
        assertArrayEquals(new int[] {61, 70}, find(0, 0, 6, 0, false));
        assertArrayEquals(new int[] {61, 70}, find(1, 3, 6, 0, false));
        assertArrayEquals(new int[] {61, 70}, find(2, 0, 0, 6, false));
    }

    @Test
    public void insetOnBothSidesDoesNotEstablishAPlateEdge() {
        assertNull(find(0, 0, 3, 3, false));
    }

    @Test
    public void disconnectedEdgeCannotBorrowTheRectangle() {
        assertNull(find(0, 0, 5, 0, true));
    }

    private static int[] find(int leftPadding, int rightPadding, int insetLeft, int insetRight, boolean hole) {
        int width = 260 + leftPadding + rightPadding, left = 120 + leftPadding, right = left + 25;
        byte[] gray = new byte[width * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        for (int y = STAFF_TOP; y <= STAFF_TOP + 4 * GAP; y += GAP)
            Arrays.fill(gray, y * width + 25, y * width + width - 25, (byte) 30);
        int[] ink = new int[HEIGHT - BAND_TOP];
        for (int y = RULE + 1; y <= RULE + 9; y++) {
            int inset = y == RULE + 8 ? 1 : y == RULE + 9 ? 2 : 0;
            Arrays.fill(gray, y * width + left + (insetRight == 0 ? inset : 0),
                    y * width + right + 1 - (insetRight > 0 ? inset : 0), (byte) 30);
            ink[y - BAND_TOP] = 26 - inset;
        }
        int edge = RULE + 10;
        Arrays.fill(gray, edge * width + left + insetLeft,
                edge * width + right + 1 - insetRight, (byte) 40);
        if (hole) gray[edge * width + left + 14] = (byte) 255;
        ink[edge - BAND_TOP] = 26 - insetLeft - insetRight - (hole ? 1 : 0);
        Arrays.fill(gray, (edge + 1) * width + left + 12, (edge + 1) * width + left + 20, (byte) 55);
        ink[edge + 1 - BAND_TOP] = 8;
        return HalfRestRuleBody.hanging(gray, width, HEIGHT, STAFF_TOP, GAP, left, right, BAND_TOP, ink);
    }
}
