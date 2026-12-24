// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EdgeHeadInkTest {
    private static final int W = 1400, H = 520;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(100,180,20,0,2),
            new PlayingTechniqueDetector.Staff(300,380,20,1,2));

    private static ScoreNoteEvent note(int x,int step,int dots,int beams,int direction) {
        return new ScoreNoteEvent(1,(x-700)/700f,step,0,2,(180-step*10f)/H,false,dots,beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,beams==0?2:0).withStemDirection(direction);
    }

    private static ScorePageInterpretation score(ScoreNoteEvent... notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,.5f,.1f,.9f),
                new MeasureRegion(.5f,1,.1f,.9f)),List.of(notes));
    }

    @Test public void rejectBlankBetweenChordStemAndBarButKeepHollowInk() {
        var original=score(note(704,1,0,0,1),note(728,4,0,0,-1),note(728,6,0,0,-1));
        byte[] g=new byte[W*H];
        Arrays.fill(g,(byte)255);
        for (int y=128; y<181; y++) g[y*W+692]=g[y*W+716]=0;
        assertEquals(2,EdgeHeadInk.apply(original,g,W,H,STAFFS).notes().size());
        Arrays.fill(g,164*W+697,164*W+711,(byte)0);
        assertSame(original,EdgeHeadInk.apply(original,g,W,H,STAFFS));
    }

    @Test public void transferShortBeamOnlyWhenFirstBeamContinues() {
        var original=score(note(1300,7,1,1,-1),note(1350,3,0,2,1),note(1376,8,0,1,-1));
        byte[] g=new byte[W*H];
        Arrays.fill(g,(byte)255);
        for (int y=144; y<=152; y++) Arrays.fill(g,y*W+1343,y*W+1364,(byte)0);
        assertSame(original,EdgeHeadInk.apply(original,g,W,H,STAFFS));
        for (int y=158; y<=166; y++) Arrays.fill(g,y*W+1290,y*W+1364,(byte)0);
        var fixed=EdgeHeadInk.apply(original,g,W,H,STAFFS);
        assertEquals(2,fixed.notes().size());
        assertEquals(2,fixed.notes().get(1).beamCount());
    }
}
