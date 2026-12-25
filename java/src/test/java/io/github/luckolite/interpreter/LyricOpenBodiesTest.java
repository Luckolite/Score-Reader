// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class LyricOpenBodiesTest {
    private static byte[] blank(){
        byte[] a=new byte[160*160]; Arrays.fill(a,(byte)255); return a;
    }
    private static void rect(byte[] a,int x0,int y0,int x1,int y1){
        for(int y=y0;y<=y1;y++)Arrays.fill(a,y*160+x0,y*160+x1+1,(byte)0);
    }
    @Test public void tallConnectedCursiveStrokeIsNotAnIsolatedOpenBody(){
        byte[] a=blank();
        rect(a,49,44,68,47);
        rect(a,65,46,68,73);
        rect(a,58,70,67,73);
        rect(a,57,63,60,73);
        assertTrue(LyricOpenBodies.letter(a,160,160,60,50,14));
    }
    @Test public void actualHollowHeadRetainsItsCounterEvenWithALongConnectedStroke(){
        byte[] a=blank();
        rect(a,54,45,66,47);rect(a,54,53,66,55);
        rect(a,53,46,55,54);rect(a,65,46,67,75);
        assertFalse(LyricOpenBodies.letter(a,160,160,60,50,14));
        assertFalse(LyricOpenBodies.letter(blank(),160,160,60,50,14));
    }
}
