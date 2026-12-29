// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class BrokenPrintTest {
    private static final int W = 220;
    private final byte[] raw = new byte[W * W];

    private void fill(int x, int y, int width, int height, int value) {
        for (int i = y; i < y + height; i++)
            Arrays.fill(raw, i * W + x, i * W + x + width, (byte) value);
    }

    @Test
    public void pairedMarksNeedStaggeredStrokesAndAnOpenCounterOnBothImages() {
        Arrays.fill(raw, (byte) 230);
        fill(93, 87, 15, 8, 35);
        fill(93, 105, 15, 8, 35);
        assertFalse(SoftPrintedGlyph.brokenNatural(raw, raw.clone(), W, W, 100, 100, 20));
        byte[] detached = raw.clone();
        fill(94, 72, 3, 17, 170);
        fill(104, 112, 3, 17, 170);
        assertTrue(SoftPrintedGlyph.brokenNatural(raw, raw.clone(), W, W, 100, 100, 20));
        assertFalse(SoftPrintedGlyph.brokenNatural(raw, detached, W, W, 100, 100, 20));
        fill(95, 94, 11, 12, 30);
        assertFalse(SoftPrintedGlyph.brokenNatural(raw, raw.clone(), W, W, 100, 100, 20));
    }

    @Test
    public void slopingBandRequiresSemanticContinuationAndAnUnbrokenCore() {
        Arrays.fill(raw, (byte) 230);
        byte[] labels = new byte[raw.length];
        for (int x = 90; x <= 155; x++) fill(x, 93 - (x - 100) / 2, 1, 14, 30);
        assertFalse(SoftPrintedGlyph.diagonalBeam(raw, raw.clone(), labels, W, W, 100, 100, 20));
        for (int i = 0; i < labels.length; i++)
            if ((raw[i] & 255) == 30 && i % W > 111) labels[i] = OmrMeasurePostProcessor.SYMBOL;
        assertTrue(SoftPrintedGlyph.diagonalBeam(raw, raw.clone(), labels, W, W, 100, 100, 20));
        byte[] connected = raw.clone();
        fill(119, 75, 8, 30, 230);
        assertFalse(SoftPrintedGlyph.diagonalBeam(connected, raw, labels, W, W, 100, 100, 20));
    }
}
