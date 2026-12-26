// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import org.junit.Test;

public class WholeRimJoinTest {
    private static final int WIDTH = 400, HEIGHT = 240, GAP = 16, Y = 72;

    @Test
    public void oppositeIslandsAroundOneUprightOpeningShareTheCenter() throws Exception {
        for (int x = 120; x < 123; x++) {
            var source = raster(x, true);
            var box = join(x, source.clone(), source);
            assertNotNull(box);
            assertEquals(x, box.x(), 1);
            assertEquals(Y, box.y(), 1);
        }
    }

    @Test
    public void noJoinForHalfOrMissingCounter() throws Exception {
        var half = raster(120, false);
        assertNull(join(120, half, half));
        var whole = raster(120, true);
        assertNull(join(120, whole, null));
        var filled = whole.clone();
        for (int y = Y - 7; y <= Y + 7; y++)
            Arrays.fill(filled, y * WIDTH + 111, y * WIDTH + 130, (byte) 20);
        assertNull(join(120, whole, filled));
        assertNull(join(120, filled, whole));
    }

    @Test
    public void shaftOnEitherPlaneVetoesAWholeValue() throws Exception {
        for (int side : new int[] {-1, 1}) {
            var whole = raster(120, true);
            var stem = whole.clone();
            for (int dy = 0; dy < GAP * 2; dy++)
                stem[(Y + side * dy) * WIDTH + 120 + side * 11] = 20;
            assertNull(join(120, stem, whole));
            assertNull(join(120, whole, stem));
        }
    }

    private static byte[] raster(int x, boolean whole) throws Exception {
        var page = new CrossedWholeHeadTest.Page();
        page.glyph(whole ? 0xe0a2 : 0xe0a3, x, Y);
        return page.gray;
    }

    private static ClosedHeadFragmentJoiner.Box join(int x, byte[] gray, byte[] original) {
        var a = new ClosedHeadFragmentJoiner.Box(x - 13, Y - 7, x - 6, Y + 3, x - 10, Y - 2);
        var b = new ClosedHeadFragmentJoiner.Box(x + 7, Y - 1, x + 13, Y + 6, x + 10, Y + 2);
        return ClosedHeadFragmentJoiner.join(gray, original, WIDTH, HEIGHT, GAP, a, b);
    }
}
