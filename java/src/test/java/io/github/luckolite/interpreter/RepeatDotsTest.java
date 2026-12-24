// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatDotsTest {
    private final byte[] g = new byte[160*160];

    public RepeatDotsTest() {
        Arrays.fill(g,(byte)255);
        for (int y = 28; y <= 115; y++) Arrays.fill(g,y*160+32,y*160+37,(byte)0);
        for (int center : new int[]{70,90}) {
            for (int y = center-4; y < center+5; y++) Arrays.fill(g,y*160+46,y*160+54,(byte)0);
        }
    }

    @Test public void requiresBothDots() {
        assertTrue(InterruptedCompoundBeam.repeatDots(g,160,160,30,100,90,20));
        for (int y=66; y<75; y++) Arrays.fill(g,y*160+46,y*160+54,(byte)255);
        assertFalse(InterruptedCompoundBeam.repeatDots(g,160,160,30,100,90,20));
    }

    @Test public void uprightFlatSurvives() {
        for (int y=48; y<=90; y++) Arrays.fill(g,y*160+68,y*160+71,(byte)0);
        assertFalse(InterruptedCompoundBeam.repeatDots(g,160,160,30,100,90,20));
    }
}
