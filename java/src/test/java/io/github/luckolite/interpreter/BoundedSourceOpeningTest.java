// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class BoundedSourceOpeningTest {
    private static final int WIDTH = 900, HEIGHT = 360, TOP = 150, GAP = 12, LEFT = 420, RIGHT = 780;
    private static final List<Integer> CURRENT = List.of(LEFT, 505, 578, 685, RIGHT);
    private static final List<Integer> COMPLETE_INTERVALS = List.of(210, 330, 505, 578, 685, RIGHT);

    @Test public void restoresTheCompleteIntervalAndKeepsTheFollowingDividers() throws Exception {
        var page = new Page();
        assertEquals(COMPLETE_INTERVALS, page.recover());
    }

    @Test public void requiresBothRasterPlanesToCorroborateEachPrefixDivider() throws Exception {
        var page = new Page();
        for (int y = TOP; y <= TOP + 4 * GAP; y++)
            if ((y - TOP) % GAP != 0) page.prepared[y * WIDTH + 210] = (byte) 229;
        assertEquals(CURRENT, page.recover());
    }

    @Test public void retainsAnIndependentlyPrintedSelectedBoundary() throws Exception {
        var page = new Page();
        for (int y = TOP; y <= TOP + 4 * GAP; y++) {
            page.raw[y * WIDTH + LEFT] = 24;
            page.prepared[y * WIDTH + LEFT] = 24;
        }
        assertEquals(CURRENT, page.recover());
    }

    private static OmrMeasurePostProcessor.SystemRun row(int top, List<Integer> cuts) {
        return new OmrMeasurePostProcessor.SystemRun(new OmrMeasurePostProcessor.StaffRun(
                top, top + 4 * GAP, GAP, cuts.get(0), cuts.get(cuts.size() - 1), cuts, 0));
    }

    private static final class Page {
        final byte[] labels = new byte[WIDTH * HEIGHT];
        final byte[] raw = new byte[WIDTH * HEIGHT];
        final byte[] prepared;

        Page() {
            Arrays.fill(raw, (byte) 229);
            for (int y = TOP; y <= TOP + 4 * GAP; y += GAP)
                Arrays.fill(raw, y * WIDTH + 90, y * WIDTH + RIGHT + 1, (byte) 39);
            for (int x : COMPLETE_INTERVALS)
                for (int y = TOP; y <= TOP + 4 * GAP; y++) {
                    raw[y * WIDTH + x] = 24;
                    labels[y * WIDTH + x] = OmrMeasurePostProcessor.STEM_OR_REST;
                }
            for (int x : new int[]{244, 270, 294, 353, 378, 399})
                for (int y = TOP + 17; y <= TOP + 24; y++)
                    for (int u = x - 5; u <= x + 5; u++) {
                        raw[y * WIDTH + u] = 29;
                        labels[y * WIDTH + u] = OmrMeasurePostProcessor.NOTEHEAD;
                    }
            prepared = raw.clone();
        }

        List<Integer> recover() throws Exception {
            var neighbors = List.of(90, 200, 370, 520, RIGHT);
            var systems = new ArrayList<>(List.of(row(TOP - 86, neighbors),
                    row(TOP, CURRENT), row(TOP + 86, neighbors)));
            var method = OmrMeasurePostProcessor.class.getDeclaredMethod("recoverBoundedSourceOpenings",
                    List.class, byte[].class, byte[].class, byte[].class, int.class, int.class,
                    SelectedMeasureOrigins.class);
            method.setAccessible(true);
            method.invoke(null, systems, labels, prepared, raw, WIDTH, HEIGHT, null);
            return systems.get(1).boundaries;
        }
    }
}
