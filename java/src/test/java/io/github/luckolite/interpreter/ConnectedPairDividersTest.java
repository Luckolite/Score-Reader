// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ConnectedPairDividersTest {
    private static final int WIDTH = 180;
    private final byte[] labels = new byte[WIDTH * 180];
    private final byte[] gray = new byte[labels.length];

    public ConnectedPairDividersTest() {
        Arrays.fill(gray, (byte) 238);
    }

    private void stroke(int x, int y, int width, int height, int label) {
        for (int row = y; row < y + height; row++) {
            int from = row * WIDTH + x;
            Arrays.fill(labels, from, from + width, (byte) label);
            Arrays.fill(gray, from, from + width, (byte) 38);
        }
    }

    private int axis(byte[] raw) {
        return OmrMeasurePostProcessor.solidAxis(labels, gray, raw, WIDTH, 92, 15, 24, 154, 66, 112);
    }

    @Test public void verifiesBothPlanesEvenNextToAHead() {
        byte[] raw = gray.clone();
        stroke(88, 24, 2, 130, 1);
        stroke(90, 46, 12, 8, 2);
        assertEquals(-1, axis(raw));
        assertEquals(88, axis(gray.clone()));
        stroke(102, 24, 2, 130, 1);
        assertEquals(-1, axis(gray.clone()));
    }

    @Test public void detachedOppositeStemsAreNotABarline() {
        stroke(88, 24, 2, 50, 1);
        stroke(88, 96, 2, 58, 1);
        assertEquals(-1, axis(gray.clone()));
    }

    private boolean tail() {
        return OmrMeasurePostProcessor.ruledTail(labels, gray, gray.clone(), WIDTH, 66, 146, 24, 154, 66, 112, 10);
    }

    @Test public void trimOnlyAfterMultipleStrokesOnOtherwiseBlankRulings() {
        for (int i = 0; i < 5; i++) {
            stroke(60, 24 + i * 10, 88, 2, 4);
            stroke(60, 114 + i * 10, 88, 2, 4);
        }
        stroke(66, 24, 2, 130, 1);
        assertFalse(tail());
        stroke(72, 24, 2, 130, 1);
        stroke(78, 24, 2, 130, 1);
        assertTrue(tail());
        stroke(113, 36, 10, 5, 5);
        assertFalse(tail());
    }

    @Test public void doNotTrimBeyondVisibleStaffExtent() {
        for (int x : new int[]{66, 72, 78}) stroke(x, 24, 2, 130, 1);
        assertFalse(tail());
    }
}
