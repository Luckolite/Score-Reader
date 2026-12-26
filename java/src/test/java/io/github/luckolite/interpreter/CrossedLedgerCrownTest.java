// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import org.junit.Test;

public class CrossedLedgerCrownTest {
    private static final int W = 200, X = 100, Y = 58, GAP = 16;
    private final byte[] labels = new byte[W * W];
    private final byte[] gray = new byte[labels.length];
    private final byte[] raw = new byte[labels.length];

    private void stroke(int left, int right, int top, int bottom, byte label, int shade) {
        for (int row = top; row <= bottom; row++)
            for (int dx = left; dx <= right; dx++) {
                int at = (Y + row) * W + X + dx;
                labels[at] = label;
                raw[at] = gray[at] = (byte) shade;
            }
    }

    private void render() {
        Arrays.fill(labels, (byte) 0);
        Arrays.fill(gray, (byte) 255);
        Arrays.fill(raw, (byte) 255);
        stroke(-4, 4, -6, -3, OmrMeasurePostProcessor.NOTEHEAD, 65);
        stroke(-6, 6, -2, 4, OmrMeasurePostProcessor.SYMBOL, 50);
        stroke(-24, 24, -2, 2, OmrMeasurePostProcessor.SYMBOL, 65);
        stroke(0, 1, 5, 56, OmrMeasurePostProcessor.STEM_OR_REST, 125);
    }

    private int crown() {
        return ClosedLedgerHeadBody.crossedCrown(labels, gray, raw, W, W, X, Y - 5, GAP);
    }

    private boolean beam() {
        return ClosedLedgerHeadBody.singleRail(labels, gray, raw, W, X, Y, GAP);
    }

    @Test public void independentHeadAndBeamDecisions() {
        render();
        assertEquals(Y, crown());
        assertFalse(beam());
        stroke(0, 30, 51, 57, OmrMeasurePostProcessor.SYMBOL, 60);
        assertTrue(beam());
        render();
        stroke(-30, 0, 51, 57, OmrMeasurePostProcessor.SYMBOL, 60);
        assertTrue(beam());
    }

    @Test public void letterOrLineDoesNotOwnAShaft() {
        render();
        stroke(-10, 10, 22, 22, (byte) 0, 255);
        stroke(8, 9, 22, 22, OmrMeasurePostProcessor.STEM_OR_REST, 65);
        assertEquals(-1, crown());
        render();
        stroke(-38, 38, -2, 2, OmrMeasurePostProcessor.SYMBOL, 60);
        assertEquals(-1, crown());
    }

    @Test public void eachPlaneMustSupportTheBodyAndCap() {
        render();
        raw[(Y - 4) * W + X] = -1;
        assertEquals(-1, crown());
        render();
        gray[(Y - 3) * W + X] = -1;
        assertEquals(-1, crown());
        render();
        stroke(-4, 4, -14, -12, OmrMeasurePostProcessor.STEM_OR_REST, 90);
        assertEquals(-1, crown());
    }

    @Test public void detachedOrAdditionalBeamsDoNotGetAnEighthOverride() {
        render();
        stroke(6, 30, 51, 57, OmrMeasurePostProcessor.SYMBOL, 55);
        assertFalse(beam());
        stroke(0, 6, 51, 57, OmrMeasurePostProcessor.SYMBOL, 55);
        stroke(0, 20, 41, 45, OmrMeasurePostProcessor.SYMBOL, 55);
        assertFalse(beam());
        render();
        stroke(-30, 30, 51, 57, OmrMeasurePostProcessor.SYMBOL, 55);
        assertFalse(beam());
    }
}
