// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class RefitWideOpeningDividerTest {
    private static final int WIDTH = 1120, HEIGHT = 350, TOP = 150, GAP = 12, DIVIDER = 291;
    private static final List<Integer> CUTS = List.of(120, 590, 708, 834, 955, 1078);

    @Test public void restoresOpeningDividerFromLocallyRefittedPrintedRails() throws Exception {
        assertEquals(List.of(120, DIVIDER, 590, 708, 834, 955, 1078), recover(true));
    }

    @Test public void aDividerInOnlyOneRasterDoesNotSplitTheOpeningMeasure() throws Exception {
        assertEquals(CUTS, recover(false));
    }

    private List<Integer> recover(boolean corroborated) throws Exception {
        byte[] original = new byte[WIDTH * HEIGHT], labels = new byte[original.length];
        Arrays.fill(original, (byte) 242);
        for (int line = 0; line < 5; line++) {
            int row = TOP + line * GAP;
            Arrays.fill(original, row * WIDTH + 120, row * WIDTH + 1079, (byte) 35);
        }
        byte[] prepared = original.clone();
        for (int row = TOP; row <= TOP + 4 * GAP; row++) {
            int at = row * WIDTH + DIVIDER;
            original[at] = 30;
            if (corroborated) prepared[at] = 30;
            labels[at] = OmrMeasurePostProcessor.STEM_OR_REST;
        }
        int nominalTop = TOP - 2 * GAP;
        var staff = new OmrMeasurePostProcessor.StaffRun(nominalTop, nominalTop + 4 * GAP, GAP, 120, 1078, CUTS, 0);
        var system = new OmrMeasurePostProcessor.SystemRun(staff);
        var method = OmrMeasurePostProcessor.class.getDeclaredMethod("recoverUntrackedOpeningDividers",
                List.class, byte[].class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        method.invoke(null, List.of(system), labels, prepared, original, WIDTH, HEIGHT);
        return system.boundaries;
    }
}
