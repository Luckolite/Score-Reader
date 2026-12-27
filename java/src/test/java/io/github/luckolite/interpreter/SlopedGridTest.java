// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SlopedGridTest {
    private static final int W = 1800, H = 220;
    private final byte[] labels = new byte[W * H], ink = new byte[W * H];
    private final List<Integer> shortRow = List.of(70, 390, 710, 1030, 1410);

    public SlopedGridTest() {
        Arrays.fill(ink, (byte)249);
        for (int y = 50; y <= 130; y += 20)
            Arrays.fill(ink, y * W + 65, y * W + 1715, (byte)93);
    }


    private void grid() {
        for (int x = 70; x <= 1670; x += 320)
            for (int y = 50; y <= 130; y++) {
                int p = y * W + x + Math.round((90 - y) * .07f);
                Arrays.fill(ink, p - 1, p + 2, (byte)55);
            }
    }

    private List<Integer> read(List<Integer> bars) {
        return RuledStripDividers.repair(labels, ink, W, H, 50, 20, 0, bars);
    }

    @Test public void openingAndClosingRulesCannotReplaceConflictingInnerCuts() {
        grid();
        var conflict = List.of(70, 410, 710, 1030, 1410);
        assertSame(conflict, read(conflict));
    }

    @Test public void extendingPastAHeadRequiresMoreHeadsAndContinuousRuling() {
        grid();
        assertSame(shortRow, read(shortRow));
        for (int y = 90; y < 110; y++)
            Arrays.fill(labels, y * W + 1400, y * W + 1420, (byte)2);
        assertSame(shortRow, read(shortRow));
        for (int y = 80; y < 103; y++)
            Arrays.fill(labels, y * W + 1530, y * W + 1555, (byte)2);
        assertEquals(List.of(70,390,710,1030,1350,1670), read(shortRow));
        for (int y = 50; y <= 130; y += 20)
            Arrays.fill(ink, y * W + 1450, y * W + 1570, (byte)249);
        assertSame(shortRow, read(shortRow));
    }
}
