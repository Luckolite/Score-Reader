// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class RisingTransferTest {
    private static final int W=240,H=320;

    private static ScoreNoteEvent n(int x, int y, int staff, int step, int beams, int stem) {
        return new ScoreNoteEvent(0,x/(float)W,step,staff,2,y/(float)H,false,0,beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,beams==0 ? 1 : 0).withStemDirection(stem);
    }

    private ScorePageInterpretation read(boolean shaft, int rails, boolean opposing) {
        var notes=List.of(n(31,110,0,4,0,0), n(34,235,1,4,0,-1),
                n(95,207,1,8,0,1),n(99,221,1,6,0,opposing ? -1 : 1),
                n(142,110,0,4,2,0),n(145,124,0,2,2,0),
                n(199,110,0,4,0,0),n(202,235,1,4,0,-1));
        var score=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,3,4)))
                .withBeamSource(ScoreBeamSource.capture(0,notes.size(),List.of(),List.of()));
        var gray=new byte[W*H];
        Arrays.fill(gray,(byte)255);
        for (int x=94;x<148;x++) for(int y=94;y<=100;y++) for(int r=0;r<rails;r++) gray[(y-13*r)*W+x]=0;
        if (shaft) for (int y=97;y<208;y++) gray[y*W+96]=0;
        return RisingTransfer.apply(score,gray,W,H,List.of(new PlayingTechniqueDetector.Staff(82,138,14,0,2),
                new PlayingTechniqueDetector.Staff(207,263,14,1,2)));
    }

    @Test public void crossingAndBassKeepSeparateDurations() {
        var score=read(true,1,true);
        assertEquals(1,score.beamSource().groups().size());
        assertTrue(score.notes().get(2).crossStaffBeam());
        assertFalse(score.notes().get(3).crossStaffBeam());
        var plan=new java.util.IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        RisingTransfer.place(score.notes(),plan);
        assertEquals(.5,plan.get(score.notes().get(2)).duration(),0);
        assertEquals(1,plan.get(score.notes().get(3)).duration(),0);
        assertEquals(1.5,plan.get(score.notes().get(5)).onset(),0);
    }

    @Test public void unconnectedOrAmbiguousShaftDoesNotClaimBeam() {
        assertTrue(read(false,1,true).beamSource().groups().isEmpty());
        assertTrue(read(true,2,true).beamSource().groups().isEmpty());
        assertTrue(read(true,1,false).beamSource().groups().isEmpty());
    }
}
