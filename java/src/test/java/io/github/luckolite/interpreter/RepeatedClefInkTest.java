// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedClefInkTest {
    private static final int W = 200, H = 180, G = 20;
    private final byte[] pixels = new byte[W * H], labels = new byte[W * H];
    public RepeatedClefInkTest() { Arrays.fill(pixels, (byte) 255); }

    private void mark(int x, int y) {
        for (int row = y - 4; row <= y + 4; row++)
            Arrays.fill(pixels, row * W + x - 3, row * W + x + 4, (byte) 0);
    }

    @Test public void requiresBulbAndSweepingTail() {
        mark(80, 60); mark(100, 60); mark(120, 60);
        assertEquals(-1, InteriorTrebleClef.bassCurl(pixels, W, 115, 60, G));
        mark(113, 80); mark(94, 98);
        assertTrue(InteriorTrebleClef.bassCurl(pixels, W, 115, 60, G) > 0);
        mark(109, 60);
        assertEquals(-1, InteriorTrebleClef.bassCurl(pixels, W, 115, 60, G));
    }

    @Test public void requireMatchingInkAndLabelsAtBothSites() {
        for (int x : new int[] {45, 145})
            for (int y = 34; y < 150; y++)
                for (int i = -14; i < 15; i++)
                    if ((y / 12 + (i + 20) / 10) % 2 == 0)
                        pixels[y * W + x + i] = 0;
        assertFalse(InteriorTrebleClef.sameTreble(labels, pixels, W, 45, 145, 90, G));
        for (int i = 0; i < pixels.length; i++)
            if (pixels[i] == 0) labels[i] = OmrMeasurePostProcessor.CLEF_OR_KEY;
        assertTrue(InteriorTrebleClef.sameTreble(labels, pixels, W, 45, 145, 90, G));
        for (int i = 0; i < pixels.length; i++)
            if (i % W > 100) pixels[i] = (byte) 255;
        assertFalse(InteriorTrebleClef.sameTreble(labels, pixels, W, 45, 145, 90, G));
    }

    @Test public void noEvidenceInMargins() {
        assertFalse(InteriorTrebleClef.sameTreble(labels, pixels, W, 20, 140, 45, G));
        assertFalse(InteriorTrebleClef.sameTreble(labels, pixels, W, 50, 190, 90, G));
    }
}
