// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class IsolatedStripRuleTest {
    @Test public void shortContinuousRuleProtectsPartialStaff() {
        int[] columns = new int[300];
        Arrays.fill(columns, 75, 95, 1);
        assertTrue(OmrMeasurePostProcessor.hasStripRule(columns, 10, 289, 10));
    }

    @Test public void repeatedBrokenRuleProtectsFadedStaff() {
        int[] columns = new int[300];
        for (int x = 50; x <= 254; x += 4) columns[x] = 1;
        assertTrue(OmrMeasurePostProcessor.hasStripRule(columns, 10, 289, 10));
    }

    @Test public void isolatedTextureDoesNotProveAStaff() {
        int[] columns = new int[300];
        Arrays.fill(columns, 90, 99, 2);
        Arrays.fill(columns, 101, 106, 1);
        Arrays.fill(columns, 180, 190, 1);
        assertFalse(OmrMeasurePostProcessor.hasStripRule(columns, 10, 289, 10));
    }
}
