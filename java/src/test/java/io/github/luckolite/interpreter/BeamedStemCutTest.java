// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.*;

public final class BeamedStemCutTest {
    @Test public void aFullStemRequiresAHeadAndASecondStem() {
        assertTrue(crosses(6, true, true, false));
        assertFalse(crosses(6, false, true, false));
        assertFalse(crosses(6, true, false, false));
        assertFalse(crosses(2, true, true, false));
        assertFalse(crosses(6, true, true, true));
    }

    private static boolean crosses(int thickness, boolean second, boolean head, boolean rule) {
        int width = 240, height = 180, x = 136, top = 50, bottom = 98;
        byte[] ink = new byte[width * height], labels = new byte[ink.length];
        Arrays.fill(ink, (byte) 255);
        for (int y = top; y <= bottom; y++) {
            for (int col : new int[] {x, x - 31}) {
                if (!second && col != x) continue;
                ink[y * width + col] = 0;
                labels[y * width + col] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
            if (rule) ink[y * width + x + 6] = 0;
        }
        for (int y = top; y < top + thickness; y++)
            for (int col = x - 31; col <= x; col++) {
                ink[y * width + col] = 0;
                labels[y * width + col] = OmrMeasurePostProcessor.SYMBOL;
            }
        if (head) for (int a = -8; a <= 8; a++)
            for (int b = -6; b <= 6; b++)
                if (Math.pow((a + .5 * b) / 7.2, 2) + Math.pow(b / 5.4, 2) <= 1)
                    ink[(bottom - 1 + b) * width + x - 7 + a] = 0;
        return OrphanStemHeads.crossesStem(labels, ink, width, height, x, top, bottom, 12);
    }
}
