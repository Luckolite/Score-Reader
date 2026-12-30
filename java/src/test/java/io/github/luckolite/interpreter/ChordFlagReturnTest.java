// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.*;

public class ChordFlagReturnTest {
    private static final int W = 140, H = 160;
    private final byte[] labels = new byte[W * H];
    private final byte[] prepared = new byte[W * H];
    private final byte[] raw = new byte[W * H];

    private void mark(int x, int y, int w, int h, int label) {
        for (int j = y; j < y + h; j++) {
            for (int i = x; i < x + w; i++) {
                int p = j * W + i;
                labels[p] = (byte) label;
                raw[p] = prepared[p] = 20;
            }
        }
    }

    private void shaft() {
        Arrays.fill(prepared, (byte) 255);
        Arrays.fill(raw, (byte) 168);
        mark(54, 60, 3, 14, OmrMeasurePostProcessor.STEM_OR_REST);
        mark(54, 74, 3, 27, OmrMeasurePostProcessor.SYMBOL);
        mark(67, 68, 4, 15, OmrMeasurePostProcessor.SYMBOL);
    }

    private boolean flag() {
        return PairedTremoloInk.chordFlagReturn(labels, prepared, raw, W, H, 55, 60, 100, 16);
    }

    @Test public void openNeighborNeedsHeelAndFreeTail() {
        shaft();
        assertFalse(flag());
        mark(55, 82, 15, 7, OmrMeasurePostProcessor.SYMBOL);
        assertTrue(flag());
        mark(55, 89, 15, 12, OmrMeasurePostProcessor.SYMBOL);
        assertFalse(flag());
    }

    @Test public void bothExposuresAndStemLabelsAreRequired() {
        shaft();
        mark(55, 82, 15, 7, OmrMeasurePostProcessor.SYMBOL);
        assertTrue(flag());
        assertFalse(PairedTremoloInk.chordFlagReturn(labels, raw, raw, W, H, 55, 60, 100, 16));
        assertFalse(PairedTremoloInk.chordFlagReturn(labels, prepared, raw, W, H, 4, 60, 100, 16));
        for (int y = 68; y < 82; y++) Arrays.fill(raw, y * W + 67, y * W + 71, (byte) 168);
        assertFalse(flag());
        shaft();
        mark(55, 82, 15, 7, OmrMeasurePostProcessor.SYMBOL);
        mark(54, 60, 3, 14, OmrMeasurePostProcessor.SYMBOL);
        assertFalse(flag());
    }

    @Test public void centeredAndSlopingDotsDoNotBend() {
        for (int pattern = 0; pattern < 3; pattern++) {
            Arrays.fill(prepared, (byte) 255);
            for (int row = 0; row < 8; row++) {
                int offset = pattern == 0 ? 1 : pattern == 1 ? row / 4 : row >= 3 && row <= 5 ? 2 : 0;
                mark(40 + offset, 40 + row, 4, 1, OmrMeasurePostProcessor.SYMBOL);
            }
            float bend = OmrScoreInterpreter.speckBend(prepared, W, 40, 40, 6, 8);
            assertEquals(pattern == 2, bend > .6f);
        }
    }
}
