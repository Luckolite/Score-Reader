// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class GraceTurnSpacingTest {
    private static ScoreNoteEvent note(int m, float x, int step, int beam, boolean tie) {
        return new ScoreNoteEvent(m,x,step,0,3,.2f,tie,0,beam,2,beam==0?1:0).withStemDirection(1);
    }

    private static ScorePageInterpretation page(boolean partial, boolean stretched, boolean tied) {
        var notes=new ArrayList<ScoreNoteEvent>();
        var columns=new ArrayList<ScoreBeamSource.Column>();
        for (int m=0;m<2;m++) {
            int step=4-m*2;
            notes.add(note(m,.08f,step+2,0,false));
            notes.add(note(m,.18f,step,partial?0:m,false));
            notes.add(note(m,.30f,step,0,m==0 || tied));
            float x=.4f;
            int j=0;
            for (int offset:new int[]{0,1,0,-1,0}) {
                var n=note(m,x,step+offset,partial?1:1+m,false);
                if (m==0) columns.add(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0,notes.size()))));
                if (m==0 || partial && j>=3) n=n.withArticulations(NoteOrnament.GRACE);
                notes.add(n);
                x+=(j==2?30:20)/(m==0?500f:stretched?300f:350f);
                ++j;
            }
            notes.add(note(m,.88f,step+1,0,false));
        }
        var group=new ScoreBeamSource.Group("turn",columns,List.of(1,1,1,1),List.of());
        return new ScorePageInterpretation(List.of(new MeasureRegion(.05f,.55f,.1f,.9f),
                new MeasureRegion(.6f,.95f,.1f,.9f)),notes)
                .withBeamSource(ScoreBeamSource.capture(0,notes.size(),List.of(group),List.of()))
                .withMeterChanges(List.of(new ScoreMeterChange(0,4,4)));
    }

    @Test public void equalPrintedGapsAcrossUnequalBars() {
        var revised=RepeatedGraceFigure.afterTie(page(false,false,true));
        for (int i=12;i<17;i++) assertTrue(ScoreNoteTiming.grace(revised.notes().get(i)));
        var other=page(false,true,true);
        assertSame(other,RepeatedGraceFigure.afterTie(other));
    }

    private static ScorePageInterpretation complete(ScorePageInterpretation page) {
        byte[] paper=new byte[1000*360];
        Arrays.fill(paper,(byte)255);
        return GraceSignInk.apply(page,new byte[paper.length],paper,1000,360,
                List.of(new PlayingTechniqueDetector.Staff(40,100,15,0,3),
                        new PlayingTechniqueDetector.Staff(140,200,15,1,3),
                        new PlayingTechniqueDetector.Staff(240,300,15,2,3)));
    }

    @Test public void partialTurnRequiresTieAndWrittenDuration() {
        var revised=complete(page(true,false,true));
        for (int i=12;i<17;i++) assertTrue(ScoreNoteTiming.grace(revised.notes().get(i)));
        var separate=page(true,false,false);
        assertSame(separate,complete(separate));
        var shortBar=page(true,false,true).withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
        assertSame(shortBar,complete(shortBar));
    }
}
