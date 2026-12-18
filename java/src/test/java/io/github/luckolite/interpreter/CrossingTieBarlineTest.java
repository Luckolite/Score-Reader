// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class CrossingTieBarlineTest {
    private static final int WIDTH = 320, HEIGHT = 220, X = 161;
    private static final int TOP = 70, GAP = 17, BOTTOM = TOP + 4 * GAP;

    private static List<?> boundaries(boolean divider, boolean stem, boolean wide) throws Exception {
        byte[] gray = new byte[WIDTH * HEIGHT], labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 255);
        for (int y = TOP; y <= BOTTOM; y += GAP) {
            Arrays.fill(gray, y * WIDTH + 25, y * WIDTH + 294, (byte) 0);
            Arrays.fill(labels, y * WIDTH + 25, y * WIDTH + 294, OmrMeasurePostProcessor.STAFF);
        }
        for (int y = TOP; y <= BOTTOM; y++) {
            labels[y * WIDTH + X] = OmrMeasurePostProcessor.STEM_OR_REST;
            if (divider) gray[y * WIDTH + X] = 0;
        }
        for (int center : new int[] {TOP + GAP + 8, TOP + 3 * GAP + 9}) {
            for (int dy = wide ? -5 : -2; dy <= (wide ? 5 : 3); dy++) {
                int reach = 20 - Math.abs(dy);
                Arrays.fill(gray, (center + dy) * WIDTH + X - reach,
                        (center + dy) * WIDTH + X + reach + 1, (byte) 0);
            }
        }
        if (stem) {
            for (int y = TOP - 14; y < TOP; y++) gray[y * WIDTH + X] = 0;
            for (int y = TOP - 20; y <= TOP - 10; y++)
                for (int x = X - 15; x <= X; x++) {
                    double dx = (x - X + 7) / 8.0, dy = (y - TOP + 15) / 5.0;
                    if (dx * dx + dy * dy > 1) continue;
                    gray[y * WIDTH + x] = 0;
                    labels[y * WIDTH + x] = OmrMeasurePostProcessor.NOTEHEAD;
                }
        }
        var find = OmrMeasurePostProcessor.class.getDeclaredMethod("findBoundaries", byte[].class,
                byte[].class, int.class, int.class, int[].class, float.class, int.class, int.class,
                float.class);
        find.setAccessible(true);
        int[] rows = {TOP, TOP + GAP, TOP + 2 * GAP, TOP + 3 * GAP, BOTTOM};
        if (divider && !stem && !wide) {
            var raw = OmrMeasurePostProcessor.class.getDeclaredMethod("rawBarlineSpansStaff",
                    byte[].class, int.class, int.class, int.class, int[].class, float.class,
                    float.class, float.class);
            raw.setAccessible(true);
            assertTrue((boolean) raw.invoke(null, gray, WIDTH, HEIGHT, X, rows, (float) GAP, 0f, 0f));
        }
        return (List<?>) find.invoke(null, labels, gray, WIDTH, HEIGHT, rows, (float) GAP, 25, 293, 0f);
    }

    @Test public void finiteDividerSurvivesTwoTies() throws Exception {
        assertEquals(List.of(25, X, 293), boundaries(true, false, false));
    }

    @Test public void tiesAndSemanticVerticalInkAloneDoNotCreateDivider() throws Exception {
        assertEquals(List.of(25, 293), boundaries(false, false, false));
    }

    @Test public void shaftWithAnAttachedHeadDoesNotCreateDivider() throws Exception {
        assertEquals(List.of(25, 293), boundaries(true, true, false));
    }

    @Test public void broadBranchesStillVetoTheDivider() throws Exception {
        assertEquals(List.of(25, 293), boundaries(true, false, true));
    }
}
