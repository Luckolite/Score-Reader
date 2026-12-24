// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleOpeningMeterTest {
    private static byte[] printed(int count, boolean open) {
        var g = new byte[120 * 120];
        Arrays.fill(g, (byte)255);
        for (int i=0; i<count; i++) {
            int center = 30 + 20*i;
            for (int y=center-8; y<=center+8; y++) {
                Arrays.fill(g, y*120+48, y*120+56, (byte)0);
                Arrays.fill(g, y*120+64, y*120+72, (byte)0);
                if (!open) Arrays.fill(g, y*120+56, y*120+64, (byte)0);
            }
        }
        return g;
    }

    @Test public void requiresStackedOpenInkInFourSpaces() {
        assertTrue(OmrMeasurePostProcessor.stackedBowls(printed(4,true), 120,120,60,20,20));
        assertFalse(OmrMeasurePostProcessor.stackedBowls(printed(3,true), 120,120,60,20,20));
        assertFalse(OmrMeasurePostProcessor.stackedBowls(printed(4,false), 120,120,60,20,20));
        assertFalse(OmrMeasurePostProcessor.stackedBowls(printed(4,true), 120,120,10,20,20));
    }
}
