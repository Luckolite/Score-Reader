// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.*;

public class BrokenSpineSignTest {
    private final byte[] ink = new byte[40*60], labels = new byte[40*60];

    private void stroke(int x, int y, int w, int h) {
        for (int j=y; j<y+h; j++) for (int i=x; i<x+w; i++) {
            int pos=(j+5)*40+i+5;
            labels[pos]=OmrMeasurePostProcessor.CLEF_OR_KEY;
            ink[pos]=48;
        }
    }

    private int sign(int width) {
        return WrittenAccidentalSelection.brokenSpineSign(labels,ink,40,5,5,width,45,15,110,155);
    }

    @Test public void interruptedSharpNeedsTwoSeparateBarsAndOpposingTips() {
        stroke(4,2,3,43);
        stroke(12,0,3,34);
        stroke(0,12,18,5);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY,sign(18));
        stroke(0,28,18,5);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP,sign(18));
        java.util.Arrays.fill(ink,5*40,13*40,(byte)220);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY,sign(18));
    }

    @Test public void clippedNaturalNeedsEmptyOppositeCorners() {
        stroke(1,0,3,19);
        stroke(1,25,3,4);
        stroke(8,13,3,32);
        stroke(1,12,10,5);
        stroke(1,28,10,5);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_NATURAL,sign(12));
        stroke(8,0,3,5);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY,sign(12));
    }
}
