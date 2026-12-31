// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class MarkedBodyTest {
    private static final int W = 100, H = 100;
    private final byte[] labels = new byte[W*H], ink = new byte[W*H], raw = new byte[W*H];

    public MarkedBodyTest() {
        Arrays.fill(ink, (byte)230);
        Arrays.fill(raw, (byte)145);
    }

    private void mark(int x, int y, int w, int h, byte label) {
        for (int j = y; j < y+h; j++)
            for (int i = x; i < x+w; i++) {
                labels[j*W+i] = label;
                ink[j*W+i] = raw[j*W+i] = 24;
            }
    }

    @Test public void requiresOvalStrokeAndContinuousStem() {
        mark(41,57,9,7,OmrMeasurePostProcessor.SYMBOL);
        mark(50,31,2,55,OmrMeasurePostProcessor.STEM_OR_REST);
        assertFalse(body());
        mark(47,41,5,5,OmrMeasurePostProcessor.SYMBOL);
        mark(52,38,3,5,OmrMeasurePostProcessor.SYMBOL);
        assertTrue(body());
        Arrays.fill(raw,64*W,82*W,(byte)245);
        assertFalse(body());
    }

    @Test public void strokeThicknessRoundsOnceAtRasterScale() {
        mark(41,36,1,9,OmrMeasurePostProcessor.SYMBOL);
        mark(49,30,1,12,OmrMeasurePostProcessor.SYMBOL);
        assertTrue(OmrScoreInterpreter.slashedRepeat(ink,W,H,45,60,12.4f));
        mark(49,42,1,1,OmrMeasurePostProcessor.SYMBOL);
        assertFalse(OmrScoreInterpreter.slashedRepeat(ink,W,H,45,60,12.4f));
    }

    private boolean body() {
        return OmrScoreInterpreter.markedBody(labels,ink,raw,W,H,45,60,10);
    }
}
