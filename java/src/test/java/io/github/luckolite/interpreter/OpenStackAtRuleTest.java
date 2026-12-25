// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class OpenStackAtRuleTest {
    private ScorePageInterpretation read(boolean solid,boolean shaft,boolean doubleBar) {
        int w=480,h=320;
        var notes=List.of(
                new ScoreNoteEvent(0,45f/140,2,0,2,117f/h,false,0,0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,2),
                new ScoreNoteEvent(0,50f/140,4,1,2,223f/h,false,0,0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,4),
                new ScoreNoteEvent(0,.9f,3,1,2,230f/h,false,0,1,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0));
        var score=new ScorePageInterpretation(List.of(new MeasureRegion(65f/w,205f/w,0,1)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
        var gray=new byte[w*h];Arrays.fill(gray,(byte)255);
        for (int y=75;y<=131;y+=14) for (int x=66;x<205;x++) gray[y*w+x]=0;
        for (int step:new int[]{1,3,6}) for (int dy=-6;dy<=6;dy++) for (int dx=-10;dx<=10;dx++)
            if (Math.abs(dy)>3 || Math.abs(dx)>4 || solid) gray[(131-step*7+dy)*w+110+dx]=0;
        if (shaft) for (int y=87;y<=151;y++) gray[y*w+120]=0;
        for(int y=211;y<265;y++) gray[y*w+125]=0;
        for(int y=75;y<=250;y++) {
            gray[y*w+191]=0;
            if (doubleBar) gray[y*w+202]=0;
        }
        return OpenStackAtRule.apply(score,gray,w,h,List.of(
                new PlayingTechniqueDetector.Staff(75,131,14,0,2),
                new PlayingTechniqueDetector.Staff(195,251,14,1,2)));
    }

    @Test public void separatedHolesShareTheStemAndHalfValue() {
        var s=read(false,true,true);
        assertEquals(List.of(6,3,1,4),s.notes().stream().map(ScoreNoteEvent::staffStep).toList());
        assertTrue(s.notes().stream().allMatch(n -> n.unbeamedDurationBeats()==2));
        assertEquals(4,s.clockContextSource().noteCount());
        var plan=new java.util.IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        assertTrue(TripleBassWitness.place(s.notes(),plan));
        assertEquals(0,plan.get(s.notes().get(0)).onset(),0);
        assertFalse(TripleBassWitness.place(s.notes().subList(0,3),new java.util.IdentityHashMap<>()));
    }
    @Test public void retainSourceWhenHoleShaftOrBoundaryMissing() {
        assertEquals(3,read(true,true,true).notes().size());
        assertEquals(3,read(false,false,true).notes().size());
        assertEquals(3,read(false,true,false).notes().size());
    }
}
