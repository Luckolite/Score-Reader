// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class StackedOvalNotchTest {
    private static List<Float> resolve(int dip, float third, int height) {
        var centers = new ArrayList<>(List.of(110f, 125f, third, 150f));
        var rows = new int[height];
        Arrays.fill(rows, 28);
        rows[30] = dip;
        StackedHeadSplitting.mergeShallowMiddleNotch(centers, rows, 30, 100, 20f);
        return centers;
    }

    @Test public void shallowNotchWithinMiddleOval() {
        assertEquals(List.of(110f, 130f, 150f), resolve(25, 135, 60));
    }

    @Test public void keepDistinctInkAndDisplacedHeads() {
        assertEquals(4, resolve(18, 135, 60).size());
        assertEquals(4, resolve(25, 140, 60).size());
        assertEquals(4, resolve(25, 135, 80).size());
    }
}
