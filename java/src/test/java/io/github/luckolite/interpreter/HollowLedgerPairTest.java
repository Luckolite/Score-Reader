// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class HollowLedgerPairTest {
    private static byte[] pair(int tilt, boolean stem, boolean ledger) {
        var page = new byte[200 * 200];
        Arrays.fill(page, (byte) 255);
        for (int y = 80; y <= 120; y++) {
            int base = y * 200 + 100;
            Arrays.fill(page, base - 12, base + 13, (byte) 0);
            int delta = y - (y < 100 ? 90 : 110);
            if (Math.abs(delta) <= 7) {
                int center = base + tilt * delta;
                Arrays.fill(page, center - 3, center + 4, (byte) 255);
            }
        }
        if (stem) for (int y = 25; y < 91; y++) page[y * 200 + 112] = 0;
        if (ledger) Arrays.fill(page, 20080, 20121, (byte) 0);
        return page;
    }
    @Test public void requiresTwoSlantedCountersAndTheirSharedStemAndLedger() {
        assertTrue(WholeHeadPocketEvidence.ledgerThird(pair(-1, true, true), 200, 200, 100, 100, 20));
        assertFalse(WholeHeadPocketEvidence.ledgerThird(pair(1, true, true), 200, 200, 100, 100, 20));
        assertFalse(WholeHeadPocketEvidence.ledgerThird(pair(-1, false, true), 200, 200, 100, 100, 20));
        assertFalse(WholeHeadPocketEvidence.ledgerThird(pair(-1, true, false), 200, 200, 100, 100, 20));
    }
}
