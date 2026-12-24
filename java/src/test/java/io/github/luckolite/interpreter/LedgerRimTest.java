// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerRimTest {
    @Test public void shellRequiresBareShaftAndTwoDifferentRules() {
        byte[] g = new byte[100*100];
        Arrays.fill(g,(byte)255);
        for (int y=35; y<=65; y++) g[100*y+50]=0;
        Arrays.fill(g,4400,4500,(byte)0);
        assertFalse(EnsembleLedgerInk.bareBetween(g,100,100,50,50,12,41,66));
        Arrays.fill(g,5638,5659,(byte)0);
        assertTrue(EnsembleLedgerInk.bareBetween(g,100,100,50,50,12,41,66));
        assertFalse(EnsembleLedgerInk.bareBetween(g,100,100,50,50,12,34,66));
        for (int y=47; y<=53; y++) Arrays.fill(g,100*y+44,100*y+57,(byte)0);
        assertFalse(EnsembleLedgerInk.bareBetween(g,100,100,50,50,12,41,66));
    }
}
