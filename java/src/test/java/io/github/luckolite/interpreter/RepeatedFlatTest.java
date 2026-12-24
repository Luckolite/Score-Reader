// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedFlatTest {
    private static final int W = 400, H = 200;
    private final byte[] labels = new byte[W * H];

    private ScoreNoteEvent note(int m, float pos, int value, boolean tied) {
        return new ScoreNoteEvent(m,pos,1,1,2,.75f,tied,0,0,value,1).withStemDirection(-1);
    }

    private List<ScoreNoteEvent> carry(ScoreNoteEvent n) {
        var notes = new ArrayList<>(List.of(note(0,.2f,-1,false),n,note(0,.8f,2,true)));
        BowlAccidental.carryRepeatedFlat(notes,0,labels,W,H,new MeasureRegion(0,1,0,1),16);
        return notes;
    }

    @Test public void repeatedAndTiedPitchInheritFlat() {
        var result=carry(note(0,.5f,2,false));
        assertEquals(-1,result.get(1).writtenAccidental());
        assertEquals(-1,result.get(2).writtenAccidental());
        assertTrue(result.get(2).tiedFromPrevious());
    }

    @Test public void unknownPrintedSignPreventsCarry() {
        for (int y=140;y<156;y++) Arrays.fill(labels,y*W+168,y*W+180,OmrMeasurePostProcessor.CLEF_OR_KEY);
        var result=carry(note(0,.5f,2,false));
        assertEquals(2,result.get(1).writtenAccidental());
        assertEquals(2,result.get(2).writtenAccidental());
    }

    @Test public void doNotCrossPrintedCancellationOrBoundary() {
        assertEquals(2,carry(note(0,.5f,0,false)).get(2).writtenAccidental());
        assertEquals(2,carry(note(1,.5f,2,false)).get(1).writtenAccidental());
        assertEquals(2,carry(note(0,.5f,2,false).withStemDirection(1)).get(1).writtenAccidental());
    }
}
