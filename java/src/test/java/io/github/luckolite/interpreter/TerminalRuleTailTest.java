// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class TerminalRuleTailTest {
    private static final int W=360,H=350;

    private ScoreNoteEvent note(int x,int y,int staff,int dots,float beats) {
        return new ScoreNoteEvent(0,x/(float)W,4,staff,2,y/(float)H,false,dots,0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,beats).withStemDirection(beats==4?0:-1);
    }

    private ScorePageInterpretation read(int rules,int rails) {
        var score=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(
                note(40,95,0,1,1),note(40,240,1,0,1),note(105,240,1,0,1),note(175,240,1,0,1),
                note(280,100,0,0,4),note(325,120,0,0,4))).withMeterChanges(List.of(new ScoreMeterChange(0,2,4)));
        byte[] gray=new byte[W*H];
        Arrays.fill(gray,(byte)255);
        for (int r=0;r<rules;r++) for(int x=206;x<=208;x++) for(int y=60;y<=275;y++)
            gray[y*W+x+11*r]=0;
        for(int k=0;k<rails;k++) for (int x=40;x<=175;x++) for(int y=270;y<=275;y++)
            gray[(y+13*k)*W+x]=0;
        return TerminalRuleTail.apply(score,gray,W,H,List.of(new PlayingTechniqueDetector.Staff(67,123,14,0,2),
                new PlayingTechniqueDetector.Staff(212,268,14,1,2)));
    }

    @Test public void letteringAfterFinalRulesDoesNotExtendTheScore() {
        var score=read(2,1);
        assertEquals(4,score.notes().size());
        assertEquals(4,score.clockContextSource().noteCount());
        var out=new java.util.IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        TerminalRuleTail.place(score.notes(),out);
        assertEquals(4,out.size());
        assertEquals(1.5,out.get(score.notes().get(0)).duration(),0);
        assertEquals(1,out.get(score.notes().get(3)).onset(),0);
    }

    @Test public void insufficientBarAndSecondaryBeamAreProtected() {
        assertEquals(6,read(1,1).notes().size());
        assertEquals(6,read(2,2).notes().size());
    }
    private ScorePageInterpretation lowCadence(boolean broad, boolean doubleBar,boolean ordinary) {
        var notes=List.of(note(42,95,0,0,1),note(42,240,1,0,1).withBeamAndStem(2,0,0),
                note(90,261,1,0,1).withStaffStep(1),note(138,289,1,0,1).withStaffStep(-3),
                note(145,275,1,0,1).withStaffStep(-1).withStemDirection(ordinary ? 1:0));
        var score=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
        byte[] g=new byte[W*H];
        java.util.Arrays.fill(g,(byte)255);
        for (int y=67;y<=268;y++) {
            g[y*W+198]=0;
            if(doubleBar) g[y*W+208]=0;
        }
        for(int y=272;y<=278;y++) for(int x=broad?124:140;x<=152;x++) g[y*W+x]=0;
        for(int y=284;y<=294;y++) for(int x=133;x<=143;x++) g[y*W+x]=0;
        return TerminalRuleTail.apply(score,g,W,H,List.of(new PlayingTechniqueDetector.Staff(67,123,14,0,2),
                new PlayingTechniqueDetector.Staff(212,268,14,1,2)));
    }

    @Test public void broadLedgerAboveSeparateHeadCannotTakeTheLastQuarter() {
        var s=lowCadence(true,true,false);
        assertEquals(4,s.notes().size());
        assertEquals(0,s.notes().get(1).beamCount());
        assertEquals(1,s.notes().get(1).unbeamedDurationBeats(),0);
        assertEquals(5,lowCadence(false,true,false).notes().size());
        assertEquals(5,lowCadence(true,false,false).notes().size());
        assertEquals(5,lowCadence(true,true,true).notes().size());
    }
}
