// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class OuterRailEndpointTest {
    private static final int LEFT = 32, END = 2024;
    private static final int[] ROWS = {47, 55, 63, 71, 79};

    private static BitSet bars() {
        var hits = new BitSet();
        hits.set(980 - LEFT - 1);
        hits.set(END - LEFT - 1, END - LEFT + 1);
        return hits;
    }

    private static List<Integer> outer(int[] evidence) {
        return MeasureBoundaryColumns.outerBoundaries(bars(), evidence.length, ROWS, 8, LEFT,
                evidence, 0, null, null);
    }

    @Test public void marginHasNoMinimumMeasureWidth() {
        for (int width : new int[]{2038, 2048, 2062, 2109}) {
            int[] printed = new int[width];
            Arrays.fill(printed, LEFT, END, 5);
            assertEquals(List.of(LEFT, 980, END, width - 1), outer(printed));
        }
    }

    @Test public void noInternalBarOrUnprovedOuterCap() {
        int[] printed = new int[2048];
        assertEquals(List.of(LEFT, 980, 2047), outer(printed));
        Arrays.fill(printed, LEFT, printed.length, 5);
        assertEquals(List.of(LEFT, 980, 2047), outer(printed));
        Arrays.fill(printed, END, printed.length, 0);
        assertEquals(List.of(LEFT, 980, 2047), MeasureBoundaryColumns.measureBoundaries(
                bars(), printed.length, ROWS, 8, LEFT, 2047, 0, null, null));
        assertEquals(List.of(LEFT, 980, END), MeasureBoundaryColumns.measureBoundaries(
                bars(), printed.length, ROWS, 8, LEFT, END, 0, null, null));
    }
}
