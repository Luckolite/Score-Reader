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
            float bend = AugmentationDotCount.speckBend(prepared, W, 40, 40, 6, 8);
            assertEquals(pattern == 2, bend > .6f);
        }
    }

    private boolean clippedTurn(boolean includeBody, boolean includePeer) throws Exception {
        var c = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var make = c.getDeclaredConstructors()[0];
        make.setAccessible(true);
        var head = make.newInstance(190, 55, 73, 72, 86, 64f, 79f);
        var peer = make.newInstance(200, 55, 73, 56, 70, 64f, 63f);
        var dot = make.newInstance(24, 82, 86, 83, 88, 84f, 85.5f);
        var body = make.newInstance(32, 82, 86, 82, 89, 84f, 85.5f);
        var method = AugmentationDotCount.class.getDeclaredMethod("bentLowerSpeck",
                byte[].class, byte[].class, int.class, int.class, c, c, float.class,
                java.util.List.class, java.util.List.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, prepared, raw, W, H, head, dot, 16f,
                includePeer ? java.util.List.of(peer) : java.util.List.of(),
                includeBody ? java.util.List.of(dot, body) : java.util.List.of(dot));
    }

    @Test public void clippedCoreNeedsMatchingOuterBendAndChord() throws Exception {
        Arrays.fill(prepared, (byte) 255);
        Arrays.fill(raw, (byte) 255);
        for (int y = 82; y <= 89; y++)
            mark(y >= 84 && y <= 87 ? 83 : 82, y, 4, 1, OmrMeasurePostProcessor.SYMBOL);
        assertFalse(clippedTurn(false, true));
        assertFalse(clippedTurn(true, false));
        assertTrue(clippedTurn(true, true));
        Arrays.fill(raw, (byte) 255);
        for (int y = 82; y <= 89; y++) Arrays.fill(raw, y*W+82, y*W+86, (byte) 20);
        assertFalse(clippedTurn(true, true));
    }
}
