// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class DeepLedgerTest {
    @Test public void separatedFullRulesAreRequired() {
        byte[] g = new byte[100*100];
        Arrays.fill(g,(byte)255);
        for (int y=61; y<=63; y++) Arrays.fill(g,y*100+38,y*100+63,(byte)0);
        assertFalse(EnsembleLedgerInk.ledgerPair(g,100,50,70,12));
        for (int y=49; y<=51; y++) Arrays.fill(g,y*100+38,y*100+63,(byte)0);
        assertTrue(EnsembleLedgerInk.ledgerPair(g,100,50,70,12));
        for (int y=49; y<=63; y++) Arrays.fill(g,y*100+38,y*100+63,(byte)0);
        assertFalse(EnsembleLedgerInk.ledgerPair(g,100,50,70,12));
    }
}
