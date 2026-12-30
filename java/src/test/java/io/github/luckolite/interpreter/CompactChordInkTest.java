// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import org.junit.Test;

public class CompactChordInkTest {
    @Test public void hollowCounterNeedsDarkShouldersAndLightCenter() {
        byte[] image=new byte[100*60];
        Arrays.fill(image,(byte)245);
        for (int y=24;y<=36;y++) Arrays.fill(image,y*100+42,y*100+59,(byte)25);
        assertFalse(OmrScoreInterpreter.diagonalBowl(image,100,60,50,30,12,true));
        for (int y=27;y<=33;y++) {
            int x=50+30-y;
            Arrays.fill(image,y*100+x-2,y*100+x+3,(byte)240);
        }
        assertTrue(OmrScoreInterpreter.diagonalBowl(image,100,60,50,30,12,true));
        assertFalse(OmrScoreInterpreter.diagonalBowl(image,100,60,50,30,20,true));
        assertFalse(OmrScoreInterpreter.diagonalBowl(image,100,60,90,30,12,true));
        Arrays.fill(image,(byte)230);
        Arrays.fill(image,2900,3200,(byte)25);
        assertFalse(OmrScoreInterpreter.diagonalBowl(image,100,60,50,30,12,true));
    }

    private static ScoreNoteEvent attack(float x,int staff,int direction,int beams,int dots) {
        return new ScoreNoteEvent(0,x,3+direction,staff,2,.3f+staff*.2f,false,dots,beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,beams==0?1:0,1,0,0,ScoreNoteEvent.CLEF_UNKNOWN,
                false,0,false,0,0,1,direction,ScoreNoteEvent.Kind.PITCHED);
    }

    @Test public void independentPickupRequiresAgreementAcrossBothOuterParts() {
        var row=new ArrayList<ScoreNoteEvent>();
        for (int staff=0;staff<2;staff++) {
            row.add(attack(.1f,staff,1,0,0));
            row.add(attack(.43f,staff,1,0,1));
            row.add(attack(.85f,staff,1,1,0));
        }
        var pickup=attack(.66f,0,-1,1,0);
        var last=attack(.85f,0,-1,1,0);
        row.add(pickup);
        row.add(last);
        var plan=new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        assertTrue(GrandStaffPulseClock.innerPickup(row,3,plan));
        assertEquals(8,plan.size());
        assertEquals(2,plan.get(pickup).onset(),0);
        assertEquals(2.5,plan.get(last).onset(),0);
        assertEquals(1.5,plan.get(row.get(1)).duration(),0);
        plan.clear();
        assertFalse(GrandStaffPulseClock.innerPickup(row,4,plan));
        row.set(3,attack(.21f,1,1,0,0));
        assertFalse(GrandStaffPulseClock.innerPickup(row,3,plan));
        row.set(3,attack(.1f,1,1,0,0));
        row.set(7,attack(.85f,0,1,1,0));
        assertFalse(GrandStaffPulseClock.innerPickup(row,3,plan));
        assertTrue(plan.isEmpty());
    }
}
