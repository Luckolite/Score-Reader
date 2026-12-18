// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import org.junit.Test;

public class SoftPrintedGlyphTest {
    private static final int W = 220;
    private final byte[] raw = new byte[W * W];

    private void line(int x, int y, int width, int height) {
        for (int i = y; i < y + height; i++)
            Arrays.fill(raw, i * W + x, i * W + x + width, (byte) 84);
    }

    @Test
    public void requiresTheStaggeredTipsAndOpenCounter() {
        Arrays.fill(raw, (byte) 230);
        line(93, 89, 15, 6);
        line(93, 106, 15, 6);
        assertFalse(SoftPrintedGlyph.natural(raw, W, W, 100, 100, 20));
        line(96, 74, 3, 35);
        line(102, 91, 3, 37);
        assertTrue(SoftPrintedGlyph.natural(raw, W, W, 100, 100, 20));
        assertFalse(SoftPrintedGlyph.sharp(raw, W, W, 100, 100, 20));
        line(97, 95, 7, 12);
        assertFalse(SoftPrintedGlyph.natural(raw, W, W, 100, 100, 20));
    }

    @Test
    public void requiresBothSlopingBarsAndExposedTips() {
        Arrays.fill(raw, (byte) 230);
        for (int x = 92; x < 109; x++) {
            int y = Math.round(100 - (x - 100) * .55f);
            line(x, y - 10, 1, 6);
            line(x, y + 5, 1, 6);
        }
        assertFalse(SoftPrintedGlyph.sharp(raw, W, W, 100, 100, 20));
        line(94, 84, 3, 41);
        line(104, 75, 3, 41);
        assertTrue(SoftPrintedGlyph.sharp(raw, W, W, 100, 100, 20));
        assertFalse(SoftPrintedGlyph.natural(raw, W, W, 100, 100, 20));
    }

    @Test
    public void aSingleRailOrClosedChannelIsInsufficient() {
        Arrays.fill(raw, (byte) 230);
        for (int x = 75; x <= 165; x++)
            line(x, 93 - (x - 100) / 2, 1, 14);
        byte[] single = raw.clone();
        for (int x = 75; x <= 165; x++)
            line(x, 113 - (x - 100) / 2, 1, 14);
        assertTrue(SoftPrintedGlyph.rails(raw, raw.clone(), W, W, 100, 100, 20));
        assertFalse(SoftPrintedGlyph.rails(raw, single, W, W, 100, 100, 20));
        for (int x = 75; x <= 165; x++)
            line(x, 105 - (x - 100) / 2, 1, 10);
        assertFalse(SoftPrintedGlyph.rails(raw, raw.clone(), W, W, 100, 100, 20));
    }
}
