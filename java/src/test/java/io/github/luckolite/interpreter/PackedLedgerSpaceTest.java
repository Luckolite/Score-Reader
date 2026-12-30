// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class PackedLedgerSpaceTest {
    private static final int W=160,H=160,X=80,Y=72;
    private final byte[] ink = new byte[W*H];

    private void print(int gap, boolean first, boolean last) {
        Arrays.fill(ink,(byte)255);
        for(int y=Y-gap/2; y<=Y+gap/2; y++) {
            int span=gap/2;
            if (y==Y-gap/2 && first || y==Y+gap/2 && last) span=gap;
            Arrays.fill(ink,y*W+X-span,y*W+X+span+1,(byte)0);
        }
    }

    @Test public void twoIndependentLedgersSurroundSolidInk() {
        for (int gap : new int[]{10,12,16,24}) {
            print(gap,true,true);
            assertTrue(OmrScoreInterpreter.packedSpace(ink,W,H,X,Y,gap));
        }
    }

    @Test public void aHoleOrSingleBorderDoesNotProveAnotherHead() {
        print(16,true,false);
        assertFalse(OmrScoreInterpreter.packedSpace(ink,W,H,X,Y,16));
        print(16,true,true);
        for (int y=Y-3; y<=Y+3; y++) Arrays.fill(ink,y*W+X-4,y*W+X+4,(byte)255);
        assertFalse(OmrScoreInterpreter.packedSpace(ink,W,H,X,Y,16));
    }

    @Test public void continuousWideBeamIsNotAStack() {
        print(16,true,true);
        for (int y=Y-4; y<=Y+4; y++) Arrays.fill(ink,y*W+X,y*W+X+32,(byte)0);
        assertFalse(OmrScoreInterpreter.packedSpace(ink,W,H,X,Y,16));
    }
}
