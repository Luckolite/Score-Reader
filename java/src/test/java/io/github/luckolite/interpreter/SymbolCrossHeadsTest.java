// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.*;
import static org.junit.Assert.*;

public class SymbolCrossHeadsTest {
    private static final int W = 192, H = 160, TOP = 54;
    private final byte[] labels = new byte[W * H];
    private final byte[] ink = new byte[W * H];

    public SymbolCrossHeadsTest() {
        Arrays.fill(ink, (byte) 255);
    }

    private void pixel(int x, int y, byte tag) {
        ink[y * W + x] = 0;
        labels[y * W + x] = tag;
    }

    private void cross(int x, int y, int gap, int dir) {
        int r = gap / 2;
        for (int i = -r; i <= r; i++) {
            pixel(x + i, y - i, SYMBOL);
            pixel(x + i, y + i, SYMBOL);
        }
        if (dir != 0)
            for (int i = r; i <= 3 * gap; i++) pixel(x - dir * r, y + dir * i, STEM_OR_REST);
    }

    private List<SymbolCrossHeads.Cross> found(int gap) {
        return SymbolCrossHeads.find(labels, ink, W, H, TOP, gap);
    }

    @Test public void thinCornerShaftsAcrossARule() {
        for (int x = 4; x < W - 4; x++) pixel(x, TOP + 10, STAFF);
        for (int x : new int[]{36, 70, 109}) cross(x, TOP + 10, 10, -1);
        byte[] before = labels.clone();
        assertEquals(List.of(36, 70, 109), found(10).stream().map(SymbolCrossHeads.Cross::x).toList());
        assertArrayEquals(before, labels);
    }

    @Test public void isolatedShaftRequiresFiniteLedger() {
        int y = TOP - 10;
        cross(70, y, 10, 1);
        assertTrue(found(10).isEmpty());
        for (int x = 60; x <= 80; x++) pixel(x, y, SYMBOL);
        assertEquals(1, found(10).size());
        for (int x = 4; x < W - 4; x++) pixel(x, y, STAFF);
        assertTrue(found(10).isEmpty());
    }

    @Test public void repeatedDownstemsAccommodateASlightIncline() {
        for (int k = 0; k < 4; k++) cross(35 + 32 * k, TOP + 28 - k, 14, 1);
        assertEquals(4, found(14).size());
    }

    @Test public void detachedCrossesAndLabelledHeadsAreNotNewSeeds() {
        for (int x : new int[]{36, 70, 109}) cross(x, TOP + 10, 10, 0);
        assertTrue(found(10).isEmpty());
        for (int x : new int[]{36, 70, 109}) cross(x, TOP + 10, 10, -1);
        for (int i = 0; i < labels.length; i++) if (labels[i] == SYMBOL) labels[i] = NOTEHEAD;
        assertTrue(found(10).isEmpty());
    }

    @Test public void attachedFilledFlagsDoNotQualify() {
        for (int x : new int[]{36, 70, 109}) {
            cross(x, TOP + 10, 10, -1);
            for (int y = TOP + 5; y <= TOP + 15; y++)
                for (int dx = -6; dx <= -1; dx++) pixel(x + dx, y, SYMBOL);
        }
        assertTrue(found(10).isEmpty());
    }
}
