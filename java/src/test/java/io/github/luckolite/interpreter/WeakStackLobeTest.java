// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class WeakStackLobeTest {
    private static int[] contour() {
        int[] rows = new int[60];
        for (int i = 0; i < rows.length; i++)
            rows[i] = (i < 40 ? 25 : 21) - Math.abs(i % 20 - 10);
        return rows;
    }

    @Test public void narrowerThirdOvalCanStillCompleteATriad() {
        var centers = new ArrayList<>(List.of(90f,110f));
        StackedHeadSplitting.recoverWeakStackLobe(centers,contour(),25,80,20);
        assertEquals(List.of(90f,110f),centers);
        var rows=contour();
        Arrays.fill(rows,46,55,21);
        StackedHeadSplitting.recoverWeakStackLobe(centers,rows,25,80,20);
        assertEquals(List.of(90f,110f,130f),centers);
    }

    @Test public void shallowNotchOppositeNarrowHead() {
        var centers = new ArrayList<>(List.of(88f,92f,110f));
        var rows=contour();
        rows[10]=20;
        Arrays.fill(rows,46,55,21);
        StackedHeadSplitting.recoverWeakStackLobe(centers,rows,25,80,20);
        assertEquals(List.of(90f,110f,130f),centers);
    }

    @Test public void rejectShallowValleyAndDisplacedShoulder() {
        var centers = new ArrayList<>(List.of(90f,110f));
        var rows=contour();
        Arrays.fill(rows,46,55,21);
        Arrays.fill(rows,36,46,19);
        StackedHeadSplitting.recoverWeakStackLobe(centers,rows,25,80,20);
        assertEquals(List.of(90f,110f),centers);
        rows=contour();
        Arrays.fill(rows,49,60,16);
        Arrays.fill(rows,55,60,21);
        StackedHeadSplitting.recoverWeakStackLobe(centers,rows,25,80,20);
        assertEquals(List.of(90f,110f),centers);
    }
}
