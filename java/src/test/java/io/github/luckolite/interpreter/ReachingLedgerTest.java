// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class ReachingLedgerTest {
    private final int w = 150, h = 175, x = 74, y = 40, gap = 16;
    private final byte[] plane = new byte[w*h];

    public ReachingLedgerTest() {
        Arrays.fill(plane,(byte) 255);
    }

    private void rect(int a, int b, int top, int bottom) {
        for (int row = top; row <= bottom; row++)
            Arrays.fill(plane, row*w+a, row*w+b+1,(byte) 0);
    }

    private int ledger(int step) {
        int top = y + (step - 8) * gap / 2 + 4;
        return CrossedChordRecovery.reachingLedgerInk(plane,w,h,x,y,top,gap);
    }

    private void setup(int step) {
        int top = y + (step - 8) * gap / 2 + 4;
        rect(x - 10,x + 10,y - 6,y + 6);
        rect(x - 9,x - 7,y,top + gap);
        rect(x - 15,x + 15,y - 2 + (step % 2)*8,y + 2 + (step % 2)*8);
        rect(x - 15,x + 15,top - gap - 6,top - gap - 2);
        rect(0,w-1,top-1,top+1);
        rect(0,w-1,top+gap-1,top+gap+1);
    }

    @Test public void twoShortRailsAndHeadOnLine() {
        setup(14);
        assertEquals(0,ledger(14));
        rect(x-15,x+15,y+14,y+18);
        assertEquals(14,ledger(14));
        rect(0,w-1,y+14,y+18);
        assertEquals(0,ledger(14));
    }

    @Test public void secondLedgerTouchesLowerRim() {
        setup(13);
        assertEquals(13,ledger(13));
        rect(x - 15,x + 15,y-2,y+2);
        assertEquals(0,ledger(13));
    }

    @Test public void secondLineDoesNotBecomeSpace() {
        setup(12);
        assertEquals(0,ledger(12));
    }

    private boolean accent() {
        return TremoloStrokeEvidence.shortAccentInk(plane,w,h,x,y,gap);
    }

    @Test public void convergingAccentRequiresShaft() {
        for (int i = 0; i < 33; i++) {
            int half = Math.max(0, 7 - i/4);
            rect(x - 23+i,x - 23+i,y+36-half-2,y+36-half+2);
            rect(x - 23+i,x - 23+i,y+36+half-2,y+36+half+2);
        }
        assertFalse(accent());
        rect(x-8,x-6,y,y+25);
        assertTrue(accent());
    }

    @Test public void parallelBeamsAndFilledBandRejected() {
        rect(x-8,x-6,y,y+28);
        rect(x-22,x+9,y+27,y+31);
        rect(x-22,x+9,y+40,y+44);
        assertFalse(accent());
        rect(x-22,x+9,y+31,y+40);
        assertFalse(accent());
    }

    @Test public void convergingInsideEdgesSurviveParallelOuterPixels() {
        rect(x-8,x-6,y,y+25);
        rect(x-21,x-11,y+28,y+31);
        rect(x-21,x-11,y+41,y+44);
        rect(x-10,x+7,y+34,y+38);
        assertFalse(accent());
        rect(x-14,x-11,y+32,y+33);
        rect(x-14,x-11,y+39,y+40);
        assertTrue(accent());
    }
}
