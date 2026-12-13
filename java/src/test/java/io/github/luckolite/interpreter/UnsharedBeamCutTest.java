// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public final class UnsharedBeamCutTest {
    private static final int WIDTH = 720;
    private static final int HEIGHT = 570;
    private static final int CUT = 160;

    @Test
    public void keepsTwoBeamedNotesInTheSameEnsembleMeasure() {
        verifyGrid(false);
    }

    @Test
    public void preservesAnIndependentlyInkedStaffBarline() {
        verifyGrid(true);
    }

    private static void verifyGrid(boolean printedRule) {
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
        for (int x : new int[] {134, 188}) {
            for (int y = 190; y <= 225; y++) {
                labels[y * WIDTH + x] = OmrMeasurePostProcessor.STEM_OR_REST;
                source[y * WIDTH + x] = 0;
            }
            for (int y = 188; y <= 193; y++) {
                Arrays.fill(labels, y * WIDTH + x + 1, y * WIDTH + x + 10,
                        OmrMeasurePostProcessor.NOTEHEAD);
                Arrays.fill(source, y * WIDTH + x + 1, y * WIDTH + x + 10, (byte) 0);
            }
        }
        for (int y : new int[] {213, 214, 215, 216, 222, 223, 224, 225})
            Arrays.fill(source, y * WIDTH + 134, y * WIDTH + 189, (byte) 0);

        byte[] prepared = source.clone();
        for (int y = 163; y <= 215; y++) {
            Arrays.fill(labels, y * WIDTH + CUT - 1, y * WIDTH + CUT + 2,
                    OmrMeasurePostProcessor.STEM_OR_REST);
            Arrays.fill(prepared, y * WIDTH + CUT - 1, y * WIDTH + CUT + 2, (byte) 0);
        }
        if (printedRule) {
            for (int y = 50; y <= 98; y++) source[y * WIDTH + CUT] = 0;
        }

        var measures = OmrMeasurePostProcessor.detectSystems(
                labels, prepared, source, WIDTH, HEIGHT, null).measures(labels, null);
        assertEquals(printedRule ? 4 : 3, measures.size());
        assertTrue(measures.get(0).left() < CUT / (float) WIDTH);
        assertEquals(printedRule, measures.get(0).right() < CUT / (float) WIDTH);
    }
}
