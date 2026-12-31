// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class LowerLedgerRunTest {
    private final byte[] ink = new byte[100 * 100];
    private final byte[] labels = new byte[100 * 100];

    public LowerLedgerRunTest() {
        Arrays.fill(ink, (byte) 255);
        for (int y = 29; y <= 75; y++) {
            labels[y * 100 + 53] = OmrMeasurePostProcessor.STEM_OR_REST;
            ink[y * 100 + 53] = 0;
        }
        for (int y : new int[]{60, 70}) Arrays.fill(ink, y * 100 + 45, y * 100 + 56, (byte) 0);
        for (int y = 28; y <= 32; y++) Arrays.fill(ink, y * 100 + 35, y * 100 + 66, (byte) 0);
    }

    private boolean present() {
        return OmrScoreInterpreter.ledgerRunInk(labels, ink, 100, 100, 50, 75, 10);
    }

    @Test public void twoShortRulesAndAStemToAThickBeam() {
        assertTrue(present());
        Arrays.fill(ink, 6045, 6056, (byte) 255);
        assertFalse(present());
    }

    @Test public void aStaffRuleCannotSubstituteForTheBeam() {
        Arrays.fill(ink, 2800, 3200, (byte) 255);
        assertFalse(present());
    }

    @Test public void nearbyWordsCannotSubstituteForAStem() {
        Arrays.fill(labels, (byte) 0);
        assertFalse(present());
    }
}
