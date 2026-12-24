// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClippedStaffIntegrationTest {
    @Test public void recoverSameBottomStaffForMeasuresAndNotes() {
        int w = 1280, h = 480;
        var g = new byte[w * h];
        var labels = new byte[g.length];
        Arrays.fill(g, (byte) 255);
        for (int top : new int[]{145, 410}) for (int i = 0; i < 5; i++) {
            int row = top + 20 * i;
            for (int y = row - 1; y < h && y <= row + 1; y++) {
                Arrays.fill(g, y*w + 12, y*w + w-12, (byte) 0);
                Arrays.fill(labels, y*w + 12, y*w + w-12, OmrMeasurePostProcessor.STAFF);
            }
        }
        for (int x : new int[]{12,420,840,1267}) for (int y = 145; y < h; y++) {
            Arrays.fill(g, y*w + x-1, y*w + x+2, (byte) 0);
            Arrays.fill(labels, y*w + x-1, y*w + x+2, (byte) 1);
        }
        var bars = OmrMeasurePostProcessor.process(labels, g, w, h);
        assertEquals(3, bars.size());
        assertEquals(1, bars.get(0).bottom(), .01);
        var staves = OmrScoreInterpreter.techniqueStaffs(labels, g, w, h, bars);
        assertEquals(2, staves.size());
        assertEquals(2, staves.get(1).count());
        assertEquals(20, staves.get(1).gap(), .5);
    }
}
