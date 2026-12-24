// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class RestHookPeerTest {
    private static void hook(byte[] ink, int x) {
        for(int y=-6; y<=6; y++)
            Arrays.fill(ink,(80+y)*300+x-6,(80+y)*300+x+7,(byte)0);
        for(int y=0; y<=30; y++) {
            int u=x-14+Math.round(.11f*y);
            Arrays.fill(ink,(80+y)*300+u-1,(80+y)*300+u+3,(byte)0);
        }
        for(int y=0; y<4; y++)Arrays.fill(ink,(80+y)*300+x-14,(80+y)*300+x,(byte)0);
    }

    @Test public void requireSlopingTailsAndMatchingBowls() {
        byte[] ink=new byte[300*160];
        Arrays.fill(ink,(byte)255);
        hook(ink,60);
        assertFalse(RepeatedQuarterRests.sameHook(ink,300,160,60,80,196,93,20));
        hook(ink,200);
        assertTrue(RepeatedQuarterRests.sameHook(ink,300,160,60,80,196,93,20));
        for(int y=74;y<=86;y++)Arrays.fill(ink,y*300+194,y*300+207,(byte)255);
        assertFalse(RepeatedQuarterRests.sameHook(ink,300,160,60,80,196,93,20));
        hook(ink,200);
        for(int y=91;y<=111;y++)Arrays.fill(ink,y*300+45,y*300+56,(byte)255);
        assertFalse(RepeatedQuarterRests.sameHook(ink,300,160,60,80,196,93,20));
    }
}
