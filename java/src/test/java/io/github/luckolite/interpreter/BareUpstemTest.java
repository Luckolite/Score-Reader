// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class BareUpstemTest {
    private final byte[] ink = new byte[160*160];

    public BareUpstemTest() {
        Arrays.fill(ink,(byte)255);
        for (int y = 40; y <= 120; y++) Arrays.fill(ink,y*160+70,y*160+73,(byte)0);
        Arrays.fill(ink,48*160,51*160,(byte)0);
        Arrays.fill(ink,61*160+70,61*160+98,(byte)0);
    }

    @Test public void allowStaffRuleAndLowSlur() {
        assertTrue(EnsembleBeamThickness.bareUpstem(ink,160,160,60,120,20));
    }

    @Test public void preserveFlagAtTip() {
        for (int y = 40; y < 55; y++) Arrays.fill(ink,y*160+70,y*160+74+y-40,(byte)0);
        assertFalse(EnsembleBeamThickness.bareUpstem(ink,160,160,60,120,20));
    }

    @Test public void requireFullShaft() {
        Arrays.fill(ink,65*160,68*160,(byte)255);
        assertFalse(EnsembleBeamThickness.bareUpstem(ink,160,160,60,120,20));
        assertFalse(EnsembleBeamThickness.bareUpstem(ink,160,160,60,55,20));
    }
}
