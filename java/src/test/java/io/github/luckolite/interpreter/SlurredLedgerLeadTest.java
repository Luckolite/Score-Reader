// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class SlurredLedgerLeadTest {
    @Test public void upstemAndSeparateBentArcAreRequired() {
        byte[] ink = new byte[120 * 110];
        Arrays.fill(ink, (byte) 240);
        for (int y = 53; y < 75; y++) ink[y * 120 + 46] = 35;
        assertFalse(OmrScoreInterpreter.ledgerLeadInk(ink, 120, 110, 40, 80, 80));
        for (int x = 51; x <= 76; x++) ink[39 * 120 + x] = 35;
        assertFalse(OmrScoreInterpreter.ledgerLeadInk(ink, 120, 110, 40, 80, 80));
        for (int y = 39; y <= 57; y++) ink[y * 120 + 76] = 35;
        assertTrue(OmrScoreInterpreter.ledgerLeadInk(ink, 120, 110, 40, 80, 80));
        for (int y = 53; y < 75; y++) ink[y * 120 + 46] = (byte) 240;
        assertFalse(OmrScoreInterpreter.ledgerLeadInk(ink, 120, 110, 40, 80, 80));
        assertFalse(OmrScoreInterpreter.ledgerLeadInk(ink, 120, 110, 40, 12, 80));
    }

    @Test public void isolatedHeadIsNotAContinuousRail() {
        byte[] ink = new byte[120 * 110];
        Arrays.fill(ink, (byte) 240);
        for (int x = 10; x <= 84; x++) {
            int y = Math.round(50 + (72 - x) * .25f);
            for (int i = -4; i <= 4; i++) ink[(y + i) * 120 + x] = 30;
        }
        assertTrue(OmrScoreInterpreter.ledgerLeadBeam(ink, 120, 110, 16, 20, 90, 72, 50));
        for (int y = 0; y < 110; y++) Arrays.fill(ink, y * 120 + 24, y * 120 + 50, (byte) 255);
        assertFalse(OmrScoreInterpreter.ledgerLeadBeam(ink, 120, 110, 16, 20, 90, 72, 50));
    }
}
