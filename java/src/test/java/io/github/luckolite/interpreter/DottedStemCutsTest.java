// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class DottedStemCutsTest {
    private static final int W=184,H=160;

    private static byte[] make(int dots, int strokes, boolean shaft) {
        byte[] ink=new byte[W*H];
        Arrays.fill(ink,(byte)229);
        if (shaft) for (int row=50;row<109;row++) ink[row*W+90]=0;
        for (int i=0;i<dots;i++)
            for (int row=34;row<=38;row++)
                Arrays.fill(ink,row*W+86+i*9,row*W+91+i*9,(byte)0);
        for(int i=0;i<strokes;i++)
            for(int dx=-8;dx<=8;dx++)
                for(int dy=-3;dy<=3;dy++)
                    ink[(79+i*14-Math.round(dx*.65f)+dy)*W+90+dx]=0;
        return ink;
    }

    private static boolean found(byte[] a,byte[] b) {
        return HeaderMeterInk.dottedStemCuts(a,b,W,H,100,58,90,20,100);
    }

    @Test public void bothCutsAndFourDotsAreRequired() {
        var a=make(4,2,true);
        assertTrue(found(a,a.clone()));
        assertFalse(found(a,a));
        assertFalse(found(a,make(4,1,true)));
        assertFalse(found(make(3,2,true),a));
        assertFalse(found(a,make(4,2,false)));
        assertFalse(found(make(4,0,true),a));
    }
    private static byte[] beams(int lowerStart,boolean left) {
        byte[] ink=new byte[W*H];
        Arrays.fill(ink,(byte)170);
        for(int row=48;row<104;row++) {
            if (left) ink[row*W+72]=36;
            ink[row*W+102]=36;
        }
        for(int row=84;row<94;row++)
            Arrays.fill(ink,row*W+72,row*W+103,(byte)36);
        for(int row=94;row<96;row++)
            Arrays.fill(ink,row*W+72,row*W+103,(byte)97);
        for(int row=96;row<105;row++)
            Arrays.fill(ink,row*W+lowerStart,row*W+103,(byte)36);
        return ink;
    }

    @Test public void faintGapSeparatesFullBeamsButHookDoesNotSpanBothStems() {
        var ink=beams(72,true);
        assertTrue(WrittenAccidentalSelection.levelBeams(ink,W,H,72,102,48,20));
        assertFalse(WrittenAccidentalSelection.levelBeams(beams(89,true),W,H,72,102,48,20));
        assertFalse(WrittenAccidentalSelection.levelBeams(beams(72,false),W,H,72,102,48,20));
        for(int row=94;row<96;row++) Arrays.fill(ink,row*W+72,row*W+103,(byte)36);
        assertFalse(WrittenAccidentalSelection.levelBeams(ink,W,H,72,102,48,20));
    }
}
