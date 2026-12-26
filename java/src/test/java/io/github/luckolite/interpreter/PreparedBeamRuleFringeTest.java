// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import org.junit.Test;

public class PreparedBeamRuleFringeTest {
    private static final int HEIGHT = 130;
    private static final int STEM = 78;
    private static final int FRINGE = 60;
    private static final float GAP = 12.5f;

    @Test
    public void bareShaftWithOnlyRuleFringesRetainsItsUnbeamedValue() {
        assertEquals(0, count(0, true, false, false, false, true));
        assertEquals(0, count(1, true, false, false, false, true));
        assertEquals(0, count(2, true, false, false, false, true));
    }

    @Test
    public void independentlyVisibleRailAndMultilineBodyAreProtected() {
        assertEquals(2, count(0, true, true, false, false, true));
        assertEquals(2, count(0, true, false, true, false, true));
    }

    @Test
    public void sourceRuleAndNarrowTerminalAreBothRequired() {
        assertEquals(2, count(0, false, false, false, false, true));
        assertEquals(2, count(0, true, false, false, false, false));
    }

    @Test
    public void attachedStemRetainsTheExistingRailOwnership() {
        assertEquals(2, count(0, true, false, false, true, true));
    }

    private static int count(int padding, boolean sourceRule, boolean sourceRail,
            boolean multirow, boolean attached, boolean physicalStem) {
        int width = 160 + padding * 2, x = STEM + padding;
        byte[] labels = new byte[width * HEIGHT], original = new byte[labels.length];
        Arrays.fill(original, (byte) 250);
        for (int y : new int[] {FRINGE + 1, FRINGE + 13}) {
            Arrays.fill(labels, y * width + 10, y * width + width - 10,
                    OmrMeasurePostProcessor.STAFF);
            if (sourceRule) Arrays.fill(original, y * width + 10, y * width + width - 10, (byte) 160);
        }
        if (physicalStem) for (int y = 51; y <= 73; y++) {
            original[y * width + x] = 55;
            original[y * width + x + 1] = 65;
        }
        if (sourceRail) Arrays.fill(original, FRINGE * width + x - 7,
                FRINGE * width + x + 10, (byte) 40);
        byte[] prepared = original.clone();
        for (int y : new int[] {FRINGE, FRINGE + 12})
            Arrays.fill(prepared, y * width + x - 18, y * width + x + 19, (byte) 157);
        var observation = new ObservedStaffRuleFringe.Observation();
        observation.frame(x, 73, false, 53, 79, 8, width - 9, 11, attached);
        observation.row(FRINGE, true);
        if (multirow) observation.row(FRINGE + 1, false);
        observation.row(FRINGE + 12, true);
        return ObservedStaffRuleFringe.withoutPreparationFringes(
                labels, prepared, original, width, HEIGHT, GAP, observation, 2);
    }
}
