// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

/** Two oblique ink bands must independently cross a continuous, labelled shaft. */
public final class CrossedDyadStrokesTest {
    private static final int WIDTH = 160, HEIGHT = 180, STEM = 74, TOP = 48;
    private final byte[] labels = new byte[WIDTH * HEIGHT];
    private final byte[] ink = new byte[labels.length];
    private int bottom, head, scale;

    private void draw(int w, int strokes, double tilt) {
        scale = w;
        bottom = TOP + Math.round(w * 1.25f) - 1;
        head = bottom + Math.round(w * .42f);
        Arrays.fill(labels, (byte) 0);
        Arrays.fill(ink, (byte) 230);
        for (int y = TOP - w / 2; y < head; y++) {
            int i = y * WIDTH + STEM;
            labels[i] = y > bottom ? OmrMeasurePostProcessor.STEM_OR_REST : OmrMeasurePostProcessor.SYMBOL;
            ink[i] = 20;
        }
        double band = (bottom + 1 - TOP) / 2.0;
        for (int t = 0; t < strokes; t++) {
            for (int x = -w / 2; x <= w / 2; x++) {
                int y = (int) Math.round(TOP + (t + .5) * band - tilt * x);
                for (int r = -w / 7; r <= w / 7; r++) ink[(y + r) * WIDTH + STEM + x] = 30;
            }
        }
    }

    private boolean passes(byte[] source) {
        return OmrScoreInterpreter.pairedStemCuts(labels, ink, source, WIDTH, HEIGHT,
                STEM + 1, head, scale, TOP, bottom);
    }

    @Test public void bothStrokesSurviveScaleChanges() {
        for (int w : new int[]{12, 16, 20, 24, 32}) {
            draw(w, 2, .45);
            assertTrue("width " + w, passes(ink.clone()));
        }
    }

    @Test public void oneStrokeOrStraightBeamsCannotOwnTheMask() {
        draw(20, 1, .45);
        assertFalse(passes(ink.clone()));
        draw(20, 2, 0);
        assertFalse(passes(ink.clone()));
        draw(20, 2, -.45);
        assertFalse(passes(ink.clone()));
    }

    @Test public void requireUnbrokenStemAndPrintedSource() {
        draw(20, 2, .45);
        byte[] blank = new byte[ink.length];
        Arrays.fill(blank, (byte) 240);
        assertFalse(passes(blank));
        for (int y = bottom + 1; y < head; y++) ink[y * WIDTH + STEM] = (byte) 230;
        assertFalse(passes(ink.clone()));
    }

    @Test public void aStackWithNoIndependentShaftIsRetained() {
        draw(20, 2, .45);
        Arrays.fill(labels, OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(passes(ink.clone()));
    }
}
