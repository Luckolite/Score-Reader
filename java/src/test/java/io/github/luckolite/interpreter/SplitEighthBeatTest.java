// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SplitEighthBeatTest {
    private static ScoreNoteEvent n(float x,int staff,int stem,int dots,int beams) {
        return new ScoreNoteEvent(0,x,3+stem*2,staff,2,.35f+.4f*staff,false,dots,beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0).withStemDirection(stem);
    }
    private static ScoreRestEvent rest(float x,int staff,double duration) {
        return new ScoreRestEvent(0,x,.35f+.4f*staff,.05f,staff,2,duration);
    }

    @Test public void alignOpeningSixteenthAgainstRestWithoutExtendingChord() {
        var dot=n(.04f,0,1,1,1);
        var plain=n(.04f,0,-1,0,1);
        var upper=plain.withStaffStep(3);
        var tail=n(.41f,0,1,0,2);
        var row=List.of(dot,plain,upper,tail,n(.04f,1,-1,0,1));
        var plan=new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        SplitEighthBeat.place(row,List.of(rest(.3f,0,.5)),2,plan);
        assertTrue(plan.isEmpty());
        SplitEighthBeat.place(row,List.of(rest(.3f,0,.5),rest(.31f,1,.5)),2,plan);
        assertEquals(4,plan.size());
        assertEquals(.75,plan.get(dot).duration(),0);
        assertEquals(.5,plan.get(plain).duration(),0);
        assertEquals(.5,plan.get(upper).duration(),0);
        assertEquals(.75,plan.get(tail).onset(),0);
    }

    @Test public void closingDottedEighthEndsAtSixteenthRest() {
        var dot=n(.76f,1,-1,1,1);
        var plain=n(.76f,1,1,0,1);
        var middle=n(.88f,1,1,0,1);
        var row=List.of(dot,plain,middle,n(.76f,0,-1,0,1),n(.88f,0,-1,0,1));
        var plan=new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        SplitEighthBeat.place(row,List.of(rest(.94f,1,.5)),4,plan);
        assertTrue(plan.isEmpty());
        SplitEighthBeat.place(row,List.of(rest(.94f,1,.25)),4,plan);
        assertEquals(3,plan.size());
        assertEquals(.5,plan.get(plain).duration(),0);
        assertEquals(3.5,plan.get(middle).onset(),0);
    }
}
