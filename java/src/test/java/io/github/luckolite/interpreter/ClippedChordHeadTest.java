// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClippedChordHeadTest {
    @Test public void preserveCutHeadWithVisibleChordPeer() {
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
        // Two identical partial heads. Only the first has a full chord peer above it.
        for (int[] point : new int[][]{{620,440},{620,480},{1050,480}}) {
            for (int y = -10; y <= 10 && point[1] + y < h; y++) {
                for (int x = -12; x <= 12; x++) {
                    if (x*x*100 + y*y*144 > 14400) continue;
                    int i = (point[1] + y) * w + point[0] + x;
                    g[i] = 0;
                    labels[i] = OmrMeasurePostProcessor.NOTEHEAD;
                }
            }
        }
        var bars = OmrMeasurePostProcessor.process(labels, g, w, h);
        var notes = OmrScoreInterpreter.extract(labels, g, w, h, bars);
        assertEquals(2, notes.size());
        assertTrue(notes.stream().allMatch(n -> n.measureIndex() == 1 && n.staffIndex() == 1));
        assertTrue(notes.stream().anyMatch(n -> n.staffStep() == 1));
        assertTrue(notes.stream().anyMatch(n -> n.staffStep() == 5));
    }
}
