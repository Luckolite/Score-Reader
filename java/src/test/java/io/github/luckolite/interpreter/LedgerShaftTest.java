// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerShaftTest {
    private final byte[] ink = new byte[100 * 120];

    public LedgerShaftTest() {
        Arrays.fill(ink,(byte)255);
        for (int y = 20; y < 81; y++) ink[y * 100 + 43] = 0;
        for (int y = 56; y <= 80; y += 12)
            Arrays.fill(ink,y*100+30,y*100+70,(byte)0);
    }

    @Test public void crossingRulesAreNotFlags() {
        assertTrue(RepeatedQuarterRests.bareLedger(ink,100,120,50,20,80,12));
        Arrays.fill(ink,7400+43,7400+51,(byte)0);
        assertFalse(RepeatedQuarterRests.bareLedger(ink,100,120,50,20,80,12));
    }

    @Test public void shortOrClippedShaftAbstains() {
        Arrays.fill(ink,3200,4700,(byte)255);
        assertFalse(RepeatedQuarterRests.bareLedger(ink,100,120,50,20,80,12));
        assertFalse(RepeatedQuarterRests.bareLedger(ink,100,120,50,50,110,12));
    }
}
