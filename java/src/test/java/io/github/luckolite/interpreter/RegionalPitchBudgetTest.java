// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.*;

public class RegionalPitchBudgetTest {
    private static final int POSITIONS = 1800 / 7;

    @Test public void denseOpeningLeavesTwoCompleteWindowsForALaterRow() {
        var budget = new OmrScoreInterpreter.RegionalPitchBudget();
        for (int i = 0; i < 18 + POSITIONS; i++) assertTrue(budget.claim(i));
        assertFalse(budget.claim(18 + POSITIONS));
        for (int i = 0; i < 18; i++) assertTrue(budget.claim(i));
        assertFalse(budget.claim(18));
    }

    @Test public void unusedSharedCapacityRemainsAvailableAfterTheReserve() {
        var budget = new OmrScoreInterpreter.RegionalPitchBudget();
        for (int i = 0; i < POSITIONS; i++) assertTrue(budget.claim(i % 18));
        for (int i = 0; i < POSITIONS; i++) assertTrue(budget.claim(i % 18));
        assertFalse(budget.claim(0));
        assertFalse(budget.claim(18));
    }

    @Test public void pageCapSurvivesInterleavingAndResetsWithANewPage() {
        for (int repeat = 0; repeat < 2; repeat++) {
            var budget = new OmrScoreInterpreter.RegionalPitchBudget();
            for (int i = 0; i < POSITIONS; i++) {
                assertTrue(budget.claim(18 + i));
                assertTrue(budget.claim(i % 18));
            }
            assertFalse(budget.claim(19));
            assertFalse(budget.claim(0));
        }
    }
}
