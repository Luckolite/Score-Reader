// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class AlignedSharpsTest {
    private static final int W = 180, H = 480;
    private final byte[] ink = new byte[W*H];
    private final ArrayList<PlayingTechniqueDetector.Staff> lines = new ArrayList<>();

    public AlignedSharpsTest() {
        Arrays.fill(ink,(byte)255);
        for (int i=0; i<4; i++) {
            int top = 80 + 100*i;
            lines.add(new PlayingTechniqueDetector.Staff(top,top+48,12,i,4));
            mark(75,top);
            mark(89,top+18);
        }
    }

    private void mark(int x,int y) {
        for (int dy=-14; dy<=14; dy++)
            ink[(y+dy)*W+x-3] = ink[(y+dy)*W+x+3] = 0;
        for (int dx=-5; dx<=5; dx++)
            ink[(y-5)*W+x+dx] = ink[(y+5)*W+x+dx] = 0;
    }

    @Test public void thirdSharpRequiresRepeatedPrint() {
        assertFalse(BracketedMeter.sharpTriplet(ink,W,H,120,lines));
        mark(103,74);
        mark(103,174);
        assertFalse(BracketedMeter.sharpTriplet(ink,W,H,120,lines));
        mark(103,274);
        assertTrue(BracketedMeter.sharpTriplet(ink,W,H,120,lines));
    }

    @Test public void misplacedThirdMarkOrClippingAbstains() {
        for (int i=0; i<4; i++) mark(103,100+100*i);
        assertFalse(BracketedMeter.sharpTriplet(ink,W,H,120,lines));
        assertFalse(BracketedMeter.sharpTriplet(ink,W,H,36,lines));
    }
}
