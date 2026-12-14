// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class HighGraceLedgerTest {
    private final byte[] ink = new byte[260 * 260];

    public HighGraceLedgerTest() {
        Arrays.fill(ink, (byte) 250);
        for (int y = 120; y <= 200; y += 20) rule(y, 110);
        for (int y = 40; y <= 100; y += 20) rule(y, 11);
    }

    private void rule(int y, int radius) {
        for (int r = y - 1; r <= y + 1; r++)
            Arrays.fill(ink, r * 260 + 130 - radius, r * 260 + 131 + radius, (byte) 20);
    }

    private boolean proves(int row) {
        return OmrScoreInterpreter.highGraceLedger(ink, 260, 260, 130, 200, 20, row, 15);
    }

    @Test public void fourthLineAgreesWithTheStaff() { assertTrue(proves(40)); }

    @Test public void missingIntermediateLedgerVetoesCorrection() {
        Arrays.fill(ink, 78 * 260, 83 * 260, (byte) 250);
        assertFalse(proves(40));
    }

    @Test public void longRuleCannotSupplyAnInterveningLedger() {
        rule(60, 60);
        assertFalse(proves(40));
    }

    @Test public void noCrossingOrSpaceDoesNotChangeARepeatedPitch() {
        assertFalse(proves(-1));
        assertFalse(proves(50));
    }
}
