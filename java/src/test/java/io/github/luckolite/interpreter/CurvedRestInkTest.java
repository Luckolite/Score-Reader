// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CurvedRestInkTest {
    private final byte[] ink = new byte[480 * 210];

    public CurvedRestInkTest() {
        Arrays.fill(ink, (byte)238);
    }

    private void box(int x, int y, int w, int h) {
        for (int j = y; j < y + h; j++) Arrays.fill(ink, j * 480 + x, j * 480 + x + w, (byte)0);
    }

    private List<CurvedRestInk.Mark> scan(byte[] source) {
        return CurvedRestInk.scan(ink, source, 480, 65, 20);
    }

    @Test public void directionOfRuleContactDistinguishesLongRests() {
        box(120, 97, 60, 9);
        box(290, 85, 59, 9);
        var signs = scan(ink);
        assertEquals(2, signs.size());
        assertEquals(2, signs.get(0).value());
        assertEquals(4, signs.get(1).value());
    }

    @Test public void ruledLinesCannotActAsRestBlocks() {
        box(0, 97, 480, 9);
        assertTrue(scan(ink).isEmpty());
    }

    @Test public void curledStrokeNeedsOriginalAndPreparedInk() {
        box(130, 110, 28, 13);
        var original = ink.clone();
        for (int j = 0; j < 26; j++) box(138 + j * 3 / 4, 112 - j, 5, 1);
        var signs = scan(ink);
        assertEquals(1, signs.size());
        assertEquals(1, signs.get(0).value());
        assertTrue(scan(original).isEmpty());
    }
}
