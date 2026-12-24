// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ReturningTailTest {
    private static byte[] ink(boolean shaft) {
        byte[] g = new byte[10000];
        Arrays.fill(g,(byte)255);
        if (shaft) for (int y = 30; y <= 78; y++) Arrays.fill(g,y*100+40,y*100+43,(byte)0);
        for (int y = 58; y < 71; y++) {
            int x = 54-(y-58);
            Arrays.fill(g,y*100+x,y*100+x+8,(byte)0);
        }
        Arrays.fill(g,7000,7200,(byte)0);
        for (int y = 72; y <= 77; y++) Arrays.fill(g,y*100+40,y*100+46,(byte)0);
        return g;
    }

    @Test public void tailRequiresContinuousShaft() {
        assertTrue(EnsembleBeamEnds.returningTail(ink(true),100,100,50,30,20));
        assertFalse(EnsembleBeamEnds.returningTail(ink(false),100,100,50,30,20));
    }

    @Test public void solidHeadCannotSupplyTaper() {
        byte[] g = ink(true);
        for (int y = 60; y < 79; y++) Arrays.fill(g,y*100+40,y*100+61,(byte)0);
        assertFalse(EnsembleBeamEnds.returningTail(g,100,100,50,30,20));
        assertFalse(EnsembleBeamEnds.returningTail(g,100,100,50,46,20));
    }
}
