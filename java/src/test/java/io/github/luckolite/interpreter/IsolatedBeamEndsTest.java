// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class IsolatedBeamEndsTest {
    @Test public void thinBareStemIsNotAFlag() {
        var g = new byte[160*160];
        Arrays.fill(g,(byte)255);
        for (int y = 40; y < 100; y++) g[y*160+70] = 0;
        for (int y = 48; y <= 96; y+=16) Arrays.fill(g,160*y,160*y+160,(byte)0);
        assertTrue(EnsembleBeamEnds.straight(g,160,160,80,40,16));
        for (int y = 76; y < 85; y++) Arrays.fill(g,160*y+70,160*y+90,(byte)0);
        assertFalse(EnsembleBeamEnds.straight(g,160,160,80,40,16));
    }

    @Test public void flagRequiresRootAndReturn() {
        var g = new byte[160*160];
        Arrays.fill(g,(byte)255);
        for (int y = 58; y <= 64; y++) Arrays.fill(g,160*y+93,160*y+99,(byte)0);
        assertFalse(EnsembleBeamEnds.flag(g,160,160,80,100,16));
        for (int y = 66; y <= 80; y++) Arrays.fill(g,160*y+101,160*y+104,(byte)0);
        assertTrue(EnsembleBeamEnds.flag(g,160,160,80,100,16));
    }

    @Test public void restPairMustAgreeAcrossItsFullHeight() {
        var g = new byte[160*160];
        Arrays.fill(g,(byte)255);
        for (int x : new int[]{42,106}) {
            assertFalse(EnsembleBeamEnds.matchingRests(g,160,160,42,106,80,16));
            for (int y = 62; y <= 99; y++) Arrays.fill(g,160*y+x-4,160*y+x+5,(byte)0);
        }
        assertTrue(EnsembleBeamEnds.matchingRests(g,160,160,42,106,80,16));
    }
}
