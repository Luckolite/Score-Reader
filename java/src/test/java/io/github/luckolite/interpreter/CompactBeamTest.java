// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class CompactBeamTest {
    private final byte[] ink = new byte[150*100];

    public CompactBeamTest() {
        Arrays.fill(ink,(byte)255);
    }

    @Test public void eachShortStemMustMeetTheIsolatedBeam() {
        int[] x = {34,54,74,98}, y = {70,64,70,71};
        for (int v=42; v<=45; v++) Arrays.fill(ink,150*v+38,150*v+103,(byte)0);
        for (int j=0; j<4; j++)
            for (int v=42; v<y[j]; v++) ink[150*v+x[j]+4]=0;
        assertTrue(GraceSignInk.rail(ink,150,100,x,y,12));
        for (int v=42; v<=45; v++) Arrays.fill(ink,150*v,150*v+150,(byte)0);
        assertFalse(GraceSignInk.rail(ink,150,100,x,y,12));
    }

    @Test public void secondaryStubMustTerminateAtTheShaft() {
        for (int v=45; v<=85; v++) ink[150*v+80]=0;
        for (int v=45; v<=52; v++) Arrays.fill(ink,150*v+70,150*v+81,(byte)0);
        assertTrue(GraceSignInk.hook(ink,150,80,48,85,12));
        for (int v=45; v<=52; v++) Arrays.fill(ink,150*v+80,150*v+92,(byte)0);
        assertFalse(GraceSignInk.hook(ink,150,80,48,85,12));
    }
}
