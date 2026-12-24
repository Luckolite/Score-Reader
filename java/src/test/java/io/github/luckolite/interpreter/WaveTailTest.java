// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class WaveTailTest {
    @Test public void narrowTailReachesBassThroughStaffRules() {
        byte[] g = new byte[100*100];
        Arrays.fill(g,(byte)255);
        for (int j = 30; j <= 70; j++) {
            int x = 40 + (int)Math.round(Math.sin(j*.4)*3);
            Arrays.fill(g, 100*j+x-2, 100*j+x+3, (byte)0);
        }
        for (int j = 38; j <= 70; j+=16) Arrays.fill(g,j*100,(j+1)*100,(byte)0);
        assertTrue(ScoreArpeggioDetector.tailContinues(g,100,100,32,48,30,70,16));
        for (int j = 50; j <= 70; j++) Arrays.fill(g,100*j+49,100*j+55,(byte)0);
        assertFalse(ScoreArpeggioDetector.tailContinues(g,100,100,32,48,30,70,16));
        assertFalse(ScoreArpeggioDetector.tailContinues(g,100,100,32,48,30,34,16));
    }
}
