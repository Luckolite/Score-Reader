// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ExposedStaffRuleTest {
    private final byte[] ink = new byte[128 * 120];
    private final byte[] labels = new byte[ink.length];

    private void line(int from, int to, int thickness, int label) {
        Arrays.fill(ink, (byte) 255);
        Arrays.fill(labels, (byte) 0);
        for (int y = 30; y < 30 + thickness; y++) {
            Arrays.fill(ink, 128 * y + from, 128 * y + to, (byte) 55);
            Arrays.fill(labels, 128 * y + from, 128 * y + to, (byte) label);
        }
    }

    private boolean staff() {
        return PrintedBeamSource.exposedStaffRule(labels, ink, 128, 120,
                42, 84, 29, 31, 96, 16, new PrintedBeamSource.Work(10000));
    }

    @Test public void narrowRuleNeedsMatchingExteriorSupport() {
        line(20, 85, 4, 4);
        assertTrue(staff());
        line(41, 111, 4, 4);
        assertTrue(staff());
        line(41, 85, 4, 4);
        assertFalse(staff());
    }

    @Test public void independentBeamInkSurvivesAtTheSamePitch() {
        line(15, 112, 4, 4);
        labels[31 * 128 + 55] = 5;
        assertFalse(staff());
        line(15, 112, 4, 5);
        assertFalse(staff());
        line(15, 112, 6, 4);
        assertFalse(staff());
    }

    @Test public void misalignedOrClippedRulesAbstain() {
        line(15, 112, 4, 4);
        var budget = new PrintedBeamSource.Work(10000);
        assertFalse(PrintedBeamSource.exposedStaffRule(labels, ink, 128, 120, 42, 84, 28, 35, 96, 16, budget));
        assertFalse(PrintedBeamSource.exposedStaffRule(labels, ink, 128, 120, 42, 84, 1, 2, 66, 16, budget));
    }
}
