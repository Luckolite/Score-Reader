// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class UncutRowTest {
    private static final int W = 1800, H = 220;
    private final byte[] labels = new byte[W * H], ink = new byte[W * H];
    private final List<Integer> outer = List.of(65, 1710);

    public UncutRowTest() {
        Arrays.fill(ink, (byte)249);
        for (int y = 50; y <= 130; y += 20)
            Arrays.fill(ink, y * W + 65, y * W + 1715, (byte)93);
    }

    private void heads() {
        for (int x : new int[]{480, 800, 1340})
            for (int y = 90; y < 100; y++) Arrays.fill(labels, y * W + x, y * W + x + 14, (byte)2);
    }

    private void tilted() {
        heads();
        for (int x = 590; x <= 1710; x += 280)
            for (int y = 50; y <= 130; y++) {
                int center = y * W + x + Math.round((90 - y) * .17f);
                Arrays.fill(ink, center - 1, center + 2, (byte)62);
            }
    }

    private List<Integer> read() {
        return RuledStripDividers.repair(labels, ink, W, H, 50, 20, 0, outer);
    }

    @Test public void obliqueStrokesNeedAClefAndNoEarlierPickup() {
        tilted();
        assertSame(outer, read());
        for (int y = 50; y <= 130; y++) {
            ink[y * W + 310] = 59;
            Arrays.fill(labels, y * W + 310, y * W + 320, (byte)3);
        }
        assertEquals(List.of(310,590,870,1150,1430,1710), read());
        for (int y = 71; y <= 98; y++) labels[y * W + 177] = 1;
        assertSame(outer, read());
    }

    @Test public void repeatedPencilLinesAloneDoNotDivideThePage() {
        for (int x = 430; x <= 1710; x += 320)
            for (int y = 50; y < 190; y++) ink[y * W + x] = (byte)224;
        assertSame(outer, read());
        heads();
        assertEquals(List.of(65,429,749,1069,1389,1710), read());
        for (int y = 130; y < 190; y++) ink[y * W + 1710] = (byte)248;
        assertSame(outer, read());
    }

    @Test public void noPreviouslyOwnedPencilCutCanMove() {
        var prior = List.of(60,749,1071,1390,1700);
        var columns = List.of(430,750,1070,1390,1710);
        assertEquals(List.of(60,430,749,1071,1390,1700), RuledStripDividers.regularColumns(columns,prior,20));
        var conflict = List.of(60,749,1000,1390,1700);
        assertSame(conflict, RuledStripDividers.regularColumns(columns,conflict,20));
        assertSame(prior, RuledStripDividers.regularColumns(List.of(720,1070,1390,1710),prior,20));
    }
}
