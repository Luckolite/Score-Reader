// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class SlantedDigitTest {
    private static byte[] ink(int shift) {
        byte[] data = new byte[10000];
        Arrays.fill(data,(byte)255);
        for (int y = 0; y < 29; y++) {
            int start = (29+y)*100+41+(28-y)*shift/28;
            Arrays.fill(data,start,start+18,(byte)0);
        }
        return data;
    }

    @Test public void requiresSlantedIsolatedInk() {
        byte[] g = ink(11);
        assertTrue(EnsembleBeamEnds.slantedDigit(g,100,100,50,50,20));
        assertFalse(EnsembleBeamEnds.slantedDigit(ink(0),100,100,50,50,20));
        assertFalse(EnsembleBeamEnds.slantedDigit(g,100,100,12,50,20));
    }

    @Test public void rejectsLedgerStroke() {
        byte[] g = ink(11);
        Arrays.fill(g,5029,5071,(byte)0);
        assertFalse(EnsembleBeamEnds.slantedDigit(g,100,100,50,50,20));
    }
}
