// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class SparseRestRowTest {
    private static byte[] paper() {
        byte[] ink = new byte[100 * 100];
        Arrays.fill(ink, (byte) 240);
        return ink;
    }

    private static void fill(byte[] raster, int x, int y, int width, int height, int color) {
        for (int j = y; j < y + height; j++) Arrays.fill(raster, j * 100 + x, j * 100 + x + width, (byte) color);
    }

    @Test public void separatesDetachedDashFromStemAndDot() {
        var raw = paper();
        fill(raw, 30, 44, 20, 5, 70);
        fill(raw, 65, 42, 2, 2, 50);
        var marks = SparseRestRow.ink(raw, 100, 4, 96, 10, 90, 10);
        assertEquals(1, marks.size());
        assertTrue(marks.get(0).dash(10, 32));
        assertFalse(marks.get(0).dash(10, 16));
        fill(raw, 34, 45, 2, 23, 50);
        assertFalse(SparseRestRow.ink(raw, 100, 4, 96, 10, 90, 10).get(0).dash(10, 32));
    }

    @Test public void needsDenseHeadAndContinuousDownstroke() {
        var gray = paper();
        var labels = new byte[gray.length];
        var box = new SparseRestRow.Mark(42, 52, 43, 77, 115);
        fill(gray, 46, 43, 2, 35, 45);
        fill(labels, 46, 43, 2, 35, 1);
        assertEquals(-1, SparseRestRow.entrance(box, gray, labels, 100, 30, 10));
        fill(gray, 42, 43, 11, 6, 42);
        fill(labels, 42, 43, 11, 6, 1);
        assertEquals(5, SparseRestRow.entrance(box, gray, labels, 100, 30, 10));
        fill(gray, 46, 62, 2, 3, 235);
        assertEquals(-1, SparseRestRow.entrance(box, gray, labels, 100, 30, 10));
    }

    @Test public void useLocalStaffAndRejectSingleRail() {
        var labels = new byte[10000];
        fill(labels, 30, 24, 42, 1, 4);
        assertEquals(-1, SparseRestRow.localTop(labels, 100, 51, 30, 10));
        for (int i = 1; i <= 4; i++) fill(labels, 30, 24 + i * 10, 42, 1, 4);
        assertEquals(24, SparseRestRow.localTop(labels, 100, 51, 30, 10));
    }

    @Test public void wideBlockIsNotAHandwrittenRest() {
        var gray = paper();
        fill(gray, 20, 40, 34, 18, 50);
        assertFalse(SparseRestRow.arches(new SparseRestRow.Mark(20, 53, 40, 57, 612), gray, 100, 30, 10));
    }
}
