// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RestedPartialEndingTest {
    private static ScoreNoteEvent note(float x, int hand, int stem, int beams, int beats) {
        return new ScoreNoteEvent(1,x,2+stem,hand,2,hand==0?.3f:.7f,
                false,0,beams,2,beats).withStemDirection(stem);
    }

    @Test public void onlyAcceptRestAfterReleaseOnHeldSide() {
        var row = new ArrayList<ScoreNoteEvent>();
        row.add(note(.1f,1,-1,0,2));
        row.add(note(.1f,0,1,0,1));
        for(int i=0;i<4;i++) row.add(note(.1f+.23f*i,0,-1,1,0));
        var out = new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        var rest = new ScoreRestEvent(1,.56f,.23f,.06f,0,2,1);
        GrandStaffPulseClock.partialEnding(row,4,out,List.of(rest));
        assertEquals(4,out.size());
        assertEquals(1.5,out.get(row.get(5)).onset(),0);
        assertEquals(.5,out.get(row.get(5)).duration(),0);
        out.clear();
        for(var bad : List.of(new ScoreRestEvent(1,.56f,.45f,.06f,0,2,1),
                new ScoreRestEvent(1,.56f,.23f,.06f,0,2,.5),
                new ScoreRestEvent(1,.4f,.23f,.06f,0,2,1))) {
            GrandStaffPulseClock.partialEnding(row,4,out,List.of(bad));
            assertTrue(out.isEmpty());
        }
        row.remove(5);
        GrandStaffPulseClock.partialEnding(row,4,out,List.of(rest));
        assertTrue(out.isEmpty());
    }

    @Test public void requireBothCurlsAndClearSpaceAboveAndBelow() {
        byte[] g=new byte[150*140];
        Arrays.fill(g,(byte)255);
        for(int y=50;y<=74;y++) {
            int start=y<54?70:y<61?57:y<68?65:57;
            int end=y<61?79:y<68?70:y<73?79:63;
            Arrays.fill(g,y*150+start,y*150+end,(byte)0);
        }
        assertFalse(RepeatedQuarterRests.crossed(g,150,140,70,55,20));
        Arrays.fill(g,66*150,67*150,(byte)0);
        assertTrue(RepeatedQuarterRests.crossed(g,150,140,70,55,20));
        for(int y=30;y<=55;y++) g[y*150+77]=0;
        assertFalse(RepeatedQuarterRests.crossed(g,150,140,70,55,20));
    }
}
