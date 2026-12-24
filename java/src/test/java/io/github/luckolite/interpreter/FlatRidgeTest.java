// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class FlatRidgeTest {
    private static byte[] strip(int width,int depth) {
        byte[] g = new byte[10000];
        Arrays.fill(g,(byte)255);
        for (int y=50-depth/2; y<50-depth/2+depth; y++)
            Arrays.fill(g,y*100+50-width/2,y*100+50-width/2+width,(byte)0);
        return g;
    }

    @Test public void longShallowRidgeExcludesSeparateRule() {
        byte[] g = strip(29,14);
        Arrays.fill(g,3600,4000,(byte)0);
        assertTrue(EnsembleBeamEnds.flatRidge(g,100,100,50,50,20));
        assertFalse(EnsembleBeamEnds.flatRidge(g,100,100,5,50,20));
    }

    @Test public void staffRuleAndGenuineHeadsPreserved() {
        assertFalse(EnsembleBeamEnds.flatRidge(strip(29,4),100,100,50,50,20));
        assertFalse(EnsembleBeamEnds.flatRidge(strip(29,19),100,100,50,50,20));
        assertFalse(EnsembleBeamEnds.flatRidge(strip(22,15),100,100,50,50,20));
    }
}
