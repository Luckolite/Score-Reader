// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class SharedRestCountTest {
    private static final int W = 160;
    private final byte[] ink = new byte[W * 180];

    public SharedRestCountTest() {
        Arrays.fill(ink, (byte) 250);
    }

    private void block(int x, int y, int width, int height) {
        for (int i = 0; i < height; i++)
            Arrays.fill(ink, (y + i) * W + x, (y + i) * W + x + width, (byte) 25);
    }

    @Test public void restNeedsBothCapsAndAHeavyMiddle() {
        block(31, 32, 96, 6);
        block(31, 25, 3, 20);
        assertEquals(-1, RecognizedMultiRestOrigins.barCenter(ink, W, 15, 145, 35, 10));
        block(124, 25, 3, 20);
        assertEquals(78, RecognizedMultiRestOrigins.barCenter(ink, W, 15, 145, 35, 10));
        Arrays.fill(ink, (byte) 245);
        block(31, 25, 3, 20);
        block(124, 25, 3, 20);
        block(31, 34, 96, 2);
        assertEquals(-1, RecognizedMultiRestOrigins.barCenter(ink, W, 15, 145, 35, 10));
    }

    @Test public void countRequiresDigitShapeAndNoOtherWords() {
        for (int x : new int[]{70, 84}) block(x, 78, 7, 24);
        assertNull(RecognizedMultiRestOrigins.betweenBars(ink, W, 180, 15, 145, 64, 116, 11));
        for (int x : new int[]{70, 84}) block(x - 4, 82, 4, 5);
        var read = RecognizedMultiRestOrigins.betweenBars(ink, W, 180, 15, 145, 64, 116, 11);
        assertNotNull(read);
        assertEquals(11, read.value());
        block(101, 80, 4, 20);
        assertNull(RecognizedMultiRestOrigins.betweenBars(ink, W, 180, 15, 145, 64, 116, 11));
    }
}
