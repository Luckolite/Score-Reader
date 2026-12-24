// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import org.junit.Test;

public final class UnlabelledStemCutTest {
    private static final int WIDTH = 720;
    private static final int HEIGHT = 570;
    private static final int CUT = 160;

    @Test public void unlabelledOvalOwnsTheShortShaft() {
        assertEquals(3, count(true, false, false, false));
    }

    @Test public void unsupportedOvalPreservesTheGrid() {
        assertEquals(4, count(false, false, false, false));
    }

    @Test public void aPeerRuleKeepsTheCut() {
        assertEquals(4, count(true, true, false, false));
    }

    @Test public void aParallelRuleKeepsTheCut() {
        assertEquals(4, count(true, false, true, false));
    }

    @Test public void uninterruptedStaffHeightKeepsTheCut() {
        assertEquals(4, count(true, false, false, true));
    }

    @Test public void fullAdjacentBarCannotSupplyASeparateHeadWall() {
        int x = 100, top = 80;
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        for (int y = top + 4; y <= top + 61; y++) gray[y * WIDTH + x] = 0;
        for (int y = top - 16; y <= top + 64; y++) gray[y * WIDTH + x + 23] = 0;
        org.junit.Assert.assertFalse(OmrMeasurePostProcessor.openHeadAboveShaft(
                gray, WIDTH, HEIGHT, x, top, 16));
    }

    private static int count(boolean oval, boolean peer, boolean parallel, boolean complete) {
        byte[] labels = new byte[WIDTH * HEIGHT];
        byte[] source = new byte[labels.length];
        Arrays.fill(source, (byte) 255);
        int[] bars = {60, 260, 460, 660};
        for (int top : new int[] {50, 165, 280, 395}) {
            for (int rule = 0; rule < 5; rule++) {
                int row = (top + rule * 12) * WIDTH;
                Arrays.fill(labels, row + 60, row + 661, OmrMeasurePostProcessor.STAFF);
                Arrays.fill(source, row + 60, row + 661, (byte) 0);
            }
            for (int x : bars)
                for (int y = top; y <= top + 48; y++)
                    labels[y * WIDTH + x] = OmrMeasurePostProcessor.STEM_OR_REST;
        }
        for (int x : bars)
            for (int y = 50; y <= 443; y++) source[y * WIDTH + x] = 0;
        for (int y = 165; y <= (complete ? 213 : 209); y++)
            source[y * WIDTH + CUT] = 0;
        if (oval) for (int dy = -6; dy <= 6; dy++) {
            for (int dx = -9; dx <= 9; dx++) {
                if (Math.pow((dx + .5 * dy) / 7.2, 2) + Math.pow(dy / 5.4, 2) <= 1)
                    source[(208 + dy) * WIDTH + CUT - 7 + dx] = 0;
            }
        }
        if (parallel) for (int y = 165; y <= 213; y++) source[y * WIDTH + CUT + 5] = 0;
        if (peer) for (int y = 50; y <= 98; y++) source[y * WIDTH + CUT] = 0;
        byte[] prepared = source.clone();
        for (int y = 163; y <= 215; y++) {
            Arrays.fill(labels, y * WIDTH + CUT - 1, y * WIDTH + CUT + 2,
                    OmrMeasurePostProcessor.STEM_OR_REST);
            Arrays.fill(prepared, y * WIDTH + CUT - 1, y * WIDTH + CUT + 2, (byte) 0);
        }
        return OmrMeasurePostProcessor.detectSystems(
                labels, prepared, source, WIDTH, HEIGHT, null).measures(labels, null).size();
    }
}
