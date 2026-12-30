// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class InteriorBeamProfileTest {
    @Test public void preserveHooksAndFusedOrMissingRails() {
        byte[] a=new byte[100*100];
        Arrays.fill(a,(byte)235);
        stroke(a,20,80,33,40);
        assertFalse(proved(a));
        stroke(a,20,80,46,53);
        assertTrue(proved(a));
        for (int y : new int[]{20,41,59}) {
            byte[] b=a.clone();
            stroke(b,30,50,y,y+7);
            assertFalse(proved(b));
            b=a.clone();
            stroke(b,50,69,y,y+7);
            assertFalse(proved(b));
        }
        assertFalse(OmrScoreInterpreter.interiorPairProfile(a,100,100,5,30,15));
    }

    private boolean proved(byte[] a) {
        return OmrScoreInterpreter.interiorPairProfile(a,100,100,50,30,15);
    }

    private void stroke(byte[] a,int l,int r,int top,int bottom) {
        for(int y=top;y<=bottom;y++) Arrays.fill(a,y*100+l,y*100+r+1,(byte)20);
    }
}
