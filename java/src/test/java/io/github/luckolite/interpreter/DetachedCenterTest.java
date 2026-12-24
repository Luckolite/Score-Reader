// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.*;

public class DetachedCenterTest {
    @Test public void staffRulesDoNotCompleteAnAugmentationDot() {
        for (int scale : new int[]{1, 2, 3}) {
            int w = 26 * scale, h = 24 * scale;
            byte[] ink = new byte[w*h];
            for (int y = 0; y < h; y++) {
                int row = y / scale;
                for (int x = 0; x < w; x++) {
                    int col = x / scale;
                    boolean rail = row == 1 || row == 2 || row == 21 || row == 22;
                    boolean ends = (row == 0 || row == 23) && (col <= 8 || col >= 17);
                    if (rail || ends || (row >= 8 && row < 16 && col >= 9 && col < 17))
                        ink[y*w+x] = 1;
                }
            }
            assertTrue(DoubleSharpGlyph.detachedCenter(ink, w, h, 20*scale));
            for (int i = 0; i < ink.length; i++) ink[i] = (byte)(ink[i] == 0 ? 255 : 0);
            assertFalse(DoubleSharpGlyph.matchesRaw(ink, w, h, 0, 0, w-1, h-1, 20*scale));
        }
    }

    @Test public void connectedArmsSurviveStaffRules() {
        int w = 24;
        byte[] ink = new byte[w*w];
        for (int y = 0; y < w; y++)
            for (int x = 0; x < w; x++)
                if (y < 2 || y > 21 || Math.abs(x-y) < 4 || Math.abs(x+y-23) < 4)
                    ink[y*w+x] = 1;
        assertFalse(DoubleSharpGlyph.detachedCenter(ink, w, w, 20));
        for (int i = 0; i < ink.length; i++) ink[i] = (byte)(ink[i] == 0 ? 255 : 0);
        assertTrue(DoubleSharpGlyph.matchesRaw(ink, w, w, 0, 0, 23, 23, 20));
    }
}
