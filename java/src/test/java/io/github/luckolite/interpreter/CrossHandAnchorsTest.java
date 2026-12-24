// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CrossHandAnchorsTest {
    private static ScoreNoteEvent beat(float x,int hand,int stem,int beam) {
        return new ScoreNoteEvent(0,x,4+stem*3,hand,2,.3f+.4f*hand,false,0,beam,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,beam==0?1:0).withStemDirection(stem);
    }

    @Test public void requireTwoIndependentRestAnchorsAndClosedBass() {
        var row=new ArrayList<>(List.of(
                beat(.02f,0,1,1),beat(.02f,0,-1,0),beat(.02f,1,-1,0),
                beat(.14f,0,1,1),beat(.27f,0,-1,0),beat(.27f,1,-1,0),
                beat(.52f,0,-1,0),beat(.52f,1,-1,0),beat(.77f,0,1,0),
                beat(.77f,0,-1,0),beat(.77f,1,-1,0)));
        var rests=List.of(new ScoreRestEvent(0,.27f,.25f,.1f,0,2,1),
                new ScoreRestEvent(0,.52f,.25f,.1f,0,2,1));
        var plan=new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        IndependentStemLines.place(row,rests,4,plan);
        assertEquals(7,plan.size());
        assertEquals(.5,plan.get(row.get(3)).onset(),0);
        plan.clear();
        row.set(5,beat(.31f,1,-1,0));
        IndependentStemLines.place(row,rests,4,plan);
        assertTrue(plan.isEmpty());
        row.set(5,beat(.27f,1,-1,0));
        row.remove(row.size()-1);
        IndependentStemLines.place(row,rests,4,plan);
        assertTrue(plan.isEmpty());
    }
}
