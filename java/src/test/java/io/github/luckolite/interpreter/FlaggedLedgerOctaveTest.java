// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class FlaggedLedgerOctaveTest {
    private static byte[] paper() {
        byte[] g = new byte[200*240];
        Arrays.fill(g,(byte)255);
        return g;
    }

    private static void line(byte[] g,int x1,int x2,int y) {
        Arrays.fill(g,y*200+x1,y*200+x2+1,(byte)0);
    }

    @Test public void oneFlagAndStaffLinesDoNotMakeTwoFlags() {
        byte[] g = paper();
        for(int y=30;y<=100;y++) line(g,110,112,y);
        for(int y=40;y<=100;y+=20) line(g,70,138,y);
        for(int i=0;i<=16;i++) line(g,110+i,113+i,32+Math.round(1.3f*i));
        assertFalse(LedgerOctaveHeads.doubleFlag(g,200,240,100,100,20));
        for(int i=0;i<=16;i++) line(g,110+i,113+i,50+Math.round(1.3f*i));
        assertTrue(LedgerOctaveHeads.doubleFlag(g,200,240,100,100,20));
        for(int y=30;y<=72;y++) line(g,110,126,y);
        assertFalse(LedgerOctaveHeads.doubleFlag(g,200,240,100,100,20));
    }

    @Test public void shaftAndThreeLedgerLinesNeedSolidLowerHead() {
        byte[] g = paper();
        for(int y=100;y<=170;y++) line(g,110,112,y);
        for(int y=120;y<=160;y+=20) line(g,80,120,y);
        assertEquals(-1,LedgerOctaveHeads.flaggedOctave(g,200,240,100,100,20,-9));
        for(int y=-10;y<=10;y++) {
            int dx = Math.round((float)Math.sqrt(121-y*y));
            line(g,100-dx,100+dx,170+y);
        }
        assertTrue(LedgerOctaveHeads.flaggedOctave(g,200,240,100,100,20,-9)>0);
        Arrays.fill(g,140*200+80,140*200+121,(byte)255);
        assertEquals(-1,LedgerOctaveHeads.flaggedOctave(g,200,240,100,100,20,-9));
    }
}
