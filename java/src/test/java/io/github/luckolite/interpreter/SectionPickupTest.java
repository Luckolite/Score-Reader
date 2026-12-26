// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class SectionPickupTest {
    private ScorePageInterpretation read(int flags, double rest) {
        int w=400,h=360;
        var g=new byte[w*h];Arrays.fill(g,(byte)255);
        var notes=List.of(new ScoreNoteEvent(1,.8f,6,0,2,210f/h,false,0,2,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0).withStemDirection(-1));
        var bars=List.of(new MeasureRegion(.6f,1,0,.45f),new MeasureRegion(0,.5f,.5f,1),
                new MeasureRegion(.51f,1,.5f,1));
        var s=new ScorePageInterpretation(bars,notes).withMeterChanges(List.of(new ScoreMeterChange(0,3,4),
                new ScoreMeterChange(1,2,4))).withRests(List.of(
                new ScoreRestEvent(1,.8f,310f/h,.05f,1,2,rest,ScoreRestEvent.Kind.LITERAL)));
        for(int j=0;j<flags;j++) for(int i=1;i<=17;i++) for(int k=-2;k<=2;k++)
            g[(210+36-10*j-Math.round(1.22f*i)+k)*w+153+i]=0;
        return RepeatedDottedCadence.apply(s,g,w,h,List.of(new PlayingTechniqueDetector.Staff(196,252,14,0,2),
                new PlayingTechniqueDetector.Staff(282,338,14,1,2)));
    }

    @Test public void newMeterAndCounterpartRestSetTheShortPickup() {
        var s=read(1,.5);
        var plan=new java.util.IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        SharedDottedDuples.pickup(s,plan);
        var n=s.notes().get(0);
        assertEquals(1,n.beamCount());
        assertEquals(0,plan.get(n).onset(),0);
        assertEquals(.5,plan.get(n).duration(),0);
    }
    @Test public void absentOrSecondFlagAndDifferentRestPreserveValue() {
        assertEquals(2,read(0,.5).notes().get(0).beamCount());
        assertEquals(2,read(2,.5).notes().get(0).beamCount());
        assertEquals(2,read(1,.25).notes().get(0).beamCount());
    }
}
