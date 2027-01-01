// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class RawNumeralComponentOrderTest {
    @Test
    public void croppedWindowKeepsBreadthFirstPixelOrderAndCharges() {
        byte[] page = new byte[60];
        Arrays.fill(page, (byte) 255);
        for (int pixel : new int[] {12, 23, 24, 32, 36}) page[pixel] = (byte) 165;
        int[] ticks = {0};
        var newAt = new ArrayList<Integer>();
        var graph = RawNumeralComponents.capture(
                page, 10, 6, 2, 1, 6, 3, 165, () -> ticks[0]++, () -> newAt.add(ticks[0]));
        assertEquals(List.of(1, 49), newAt);
        assertEquals(55, ticks[0]);
        assertEquals(2, graph.components().size());
        var first = graph.components().get(0);
        assertEquals(List.of(2, 1, 4, 3), List.of(first.left, first.top, first.right, first.bottom));
        assertEquals(4, first.size());
        assertEquals(List.of(12, 23, 24, 32),
                List.of(first.pixel(0), first.pixel(1), first.pixel(2), first.pixel(3)));
        assertEquals(36, graph.components().get(1).pixel(0));
    }

    @Test
    public void freezingTheLastPixelCanStillExhaustTheBudget() {
        byte[] page = {(byte) 255};
        int[] ticks = {0}, components = {0};
        var exhausted = new IllegalStateException("budget");
        try {
            RawNumeralComponents.capture(page, 1, 1, 0, 0, 0, 0, () -> {
                if (++ticks[0] == 1) page[0] = 0;
                if (ticks[0] == 4) throw exhausted;
            }, () -> components[0]++);
            fail("Expected the final coordinate charge");
        } catch (IllegalStateException actual) {
            assertSame(exhausted, actual);
        }
        assertEquals(1, components[0]);
        assertEquals(4, ticks[0]);
    }
    @Test
    public void batchedThresholdMasksKeepIndependentBitsAcrossWordAndRowBoundaries() {
        int width = 350, height = 200;
        byte[] page = new byte[width * height];
        var random = new java.util.Random(48);
        for (int trial = 0; trial < 96; trial++) {
            if (trial % 3 == 0) Arrays.fill(page, (byte) 255);
            else if (trial % 3 == 1) random.nextBytes(page);
            else {
                Arrays.fill(page, (byte) 255);
                for (int i = 0; i < 1000; i++) page[random.nextInt(page.length)] = (byte) random.nextInt(256);
            }
            int[] widths = {1, 7, 63, 64, 65, 127, 128, 341};
            int w = widths[trial % widths.length], h = 1 + random.nextInt(196);
            int left = random.nextInt(width - w + 1), top = random.nextInt(height - h + 1);
            int[][] options = {{165}, {255, 0}, {130, 165, 130}, {185, 115, 165, 145}};
            int[] levels = options[trial % options.length];
            var batch = RawNumeralComponents.batchLongWindow(
                    page, width, height, left, top, left + w - 1, top + h - 1, levels);
            for (int level : levels) {
                var expected = new java.util.BitSet(w * h);
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        if ((page[(top + y) * width + left + x] & 255) <= level)
                            expected.set(y * w + x);
                    }
                }
                var actual = batch.takeNext();
                if (expected.isEmpty()) assertNull(actual);
                else {
                    assertEquals(expected, actual);
                    actual.clear(); // Duplicate levels must not share mutable masks.
                }
            }
        }
    }
}
