// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class TripleBassWitnessTest {
    private static final int W=940, H=460;
    private final byte[] gray=new byte[W*H];

    private ScorePageInterpretation read(boolean doubleRail, boolean dotted) {
        Arrays.fill(gray,(byte)255);
        var staffs = new ArrayList<PlayingTechniqueDetector.Staff>();
        for (int i=0; i<2; i++) staffs.add(new PlayingTechniqueDetector.Staff(60+i*240,140+i*240,20,i,2));
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m=0; m<2; m++) {
            bars.add(new MeasureRegion(m/2f,(m+1)/2f,0,1));
            for (int x : new int[]{40,100,180,330,396}) {
                notes.add(new ScoreNoteEvent(m,x/470f,4,0,2,100f/H,false,dotted && x==40 ? 1:0,
                        x==180 ? 0:2,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,x==180 ? 1:0));
                if (x==40 || x==180 || x==330)
                    notes.add(new ScoreNoteEvent(m,x/470f,4,1,2,340f/H,false,0,1,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0));
            }
            for (int left : new int[]{40,330}) for(int x=left;x<=left+62;x++)
                for(int y=44;y<51;y++) {
                    gray[y*W+m*470+x]=0;
                    if(doubleRail) gray[(y+13)*W+m*470+x]=0;
                }
        }
        var score=new ScorePageInterpretation(bars,notes).withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
        return TripleBassWitness.apply(score,gray,W,H,staffs);
    }

    @Test public void confirmedRailsAlignToThreeQuarterBass() {
        var row=read(false,false).notes().subList(0,8);
        assertEquals(1,row.get(0).beamCount());
        assertEquals(0,row.get(1).beamCount());
        var plan=new java.util.IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        assertTrue(TripleBassWitness.place(row,plan));
        assertEquals(8,plan.size());
        assertEquals(2.5,plan.get(row.get(7)).onset(),0);
        assertEquals(1,plan.get(row.get(1)).duration(),0);
    }

    @Test public void secondRailOrPrintedDotDefeatsPulse() {
        assertEquals(2,read(true,false).notes().get(0).beamCount());
        assertEquals(2,read(false,true).notes().get(0).beamCount());
    }
}
