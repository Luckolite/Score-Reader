// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleLedgerInkTest {
    private static final int W=400, H=480;
    private final byte[] gray=new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> staffs=List.of(
            new PlayingTechniqueDetector.Staff(48,112,16,0,3),
            new PlayingTechniqueDetector.Staff(208,272,16,1,3),
            new PlayingTechniqueDetector.Staff(368,432,16,2,3));

    public EnsembleLedgerInkTest() {
        Arrays.fill(gray,(byte)255);
    }

    private void rule(int x,int y) {
        for(int v=y-2;v<=y+2;v++) Arrays.fill(gray,v*W+x-16,v*W+x+17,(byte)0);
    }

    private ScoreNoteEvent note(int x,int y,int step) {
        return new ScoreNoteEvent(0,x/(float)W,step,1,3,y/(float)H,false,0,0,2,1)
                .withStemDirection(step<0?1:-1);
    }

    private List<ScoreNoteEvent> run(ScoreNoteEvent... notes) {
        var p=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(notes));
        return EnsembleLedgerInk.apply(p,gray,W,H,staffs).notes();
    }

    @Test public void twoOppositeLedgerSpacesAndCenteredSecondLedger() {
        rule(80,192);
        rule(160,288);
        rule(240,288);
        rule(240,304);
        var n=run(note(80,184,10),note(160,296,-2),note(240,304,-3));
        assertEquals(11,n.get(0).staffStep());
        assertEquals(-3,n.get(1).staffStep());
        assertEquals(-4,n.get(2).staffStep());
    }

    @Test public void singleRuleOrExplicitAccidentalDoesNotMovePitch() {
        rule(80,192);
        rule(160,288);
        var n=run(note(80,184,10),note(160,296,-2).withWrittenAccidental(1));
        assertEquals(10,n.get(0).staffStep());
        assertEquals(-2,n.get(1).staffStep());
    }

    @Test public void centeredFirstLedgerIsNotAnOuterSpace() {
        rule(80,192);
        rule(160,288);
        var n=run(note(80,192,10),note(160,288,-2));
        assertEquals(10,n.get(0).staffStep());
        assertEquals(-2,n.get(1).staffStep());
    }
}
