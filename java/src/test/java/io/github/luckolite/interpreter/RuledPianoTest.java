// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class RuledPianoTest {
    @Test public void crossingTheRuleRequiresAnOpenBowlAndSlantedDescender() {
        int w = 90, h = 64, x = 40, y = 30;
        byte[] b = new byte[w*h];
        Arrays.fill(b, (byte) 255);
        Arrays.fill(b, w*(y-1), w*(y+2), (byte) 0);
        for (int j = -11; j <= 9; j++) {
            int c = (y+j)*w+x-Math.round(j*.47f);
            Arrays.fill(b, c-3, c+4, (byte) 0);
            if (j < 0) Arrays.fill(b, c+9, c+16, (byte) 0);
        }
        assertFalse(ScoreDynamicsDetector.ruledPiano(b,w,h,x,y,15));
        Arrays.fill(b, (y-11)*w+x, (y-11)*w+x+17, (byte) 0);
        assertTrue(ScoreDynamicsDetector.ruledPiano(b,w,h,x,y,15));
        byte[] noTail = b.clone();
        Arrays.fill(noTail, (y+2)*w, noTail.length, (byte) 255);
        assertFalse(ScoreDynamicsDetector.ruledPiano(noTail,w,h,x,y,15));
        for (int j = y-10; j < y; j++) Arrays.fill(b, j*w+x, j*w+x+18, (byte) 0);
        assertFalse(ScoreDynamicsDetector.ruledPiano(b,w,h,x,y,15));
        assertFalse(ScoreDynamicsDetector.ruledPiano(b,w,h,1,y,15));
    }
}
