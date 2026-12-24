// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedDenseThirdsTest {
    private static final int W=400, H=400;
    private final byte[] gray=new byte[W*H], labels=new byte[W*H];

    public RepeatedDenseThirdsTest() {
        Arrays.fill(gray,(byte)255);
        Arrays.fill(labels,OmrMeasurePostProcessor.CLEF_OR_KEY);
        for (int y=128;y<144;y++) Arrays.fill(gray,y*W+190,y*W+210,(byte)0);
    }

    private ScoreNoteEvent note(int x,int y,int step) {
        return new ScoreNoteEvent(0,x/(float)W,step,0,2,y/(float)H,false,0,0,2,1).withStemDirection(1);
    }

    private List<ScoreNoteEvent> run(int peer,int root) {
        var source=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(
                note(80,128,6),note(80,144,peer).withWrittenAccidental(-1),
                note(200,124,7),note(200,148,3),note(200,184,root)));
        return RepeatedDenseThirds.apply(source,labels,gray,W,H,List.of(
                new PlayingTechniqueDetector.Staff(112,176,16,0,2),
                new PlayingTechniqueDetector.Staff(272,336,16,1,2))).notes();
    }

    @Test public void exactPeerAndLowerAnchorCorrectSpreadThird() {
        var n=run(4,-1);
        assertEquals(6,n.get(2).staffStep());
        assertEquals(4,n.get(3).staffStep());
        assertEquals(-1,n.get(3).writtenAccidental());
        assertEquals(-1,n.get(4).staffStep());
    }

    @Test public void requireIndependentPeerAndConsistentAnchor() {
        assertEquals(7,run(3,-1).get(2).staffStep());
        assertEquals(3,run(4,-2).get(3).staffStep());
    }

    @Test public void ledgerInkWithoutCompetingSymbolPreservesChord() {
        Arrays.fill(labels,OmrMeasurePostProcessor.NOTEHEAD);
        assertEquals(7,run(4,-1).get(2).staffStep());
    }

    @Test public void actualSeparatedHeadsPreserveWideChord() {
        Arrays.fill(gray,(byte)255);
        var n=run(4,-1);
        assertEquals(7,n.get(2).staffStep());
        assertEquals(3,n.get(3).staffStep());
    }
}
