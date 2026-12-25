// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class CompoundRailPacketsTest {
    private static final int W=1500,H=360;
    private ScorePageInterpretation read(boolean two, boolean inherited) {
        byte[] gray=new byte[W*H]; Arrays.fill(gray,(byte)255);
        var bars=new ArrayList<MeasureRegion>();
        var notes=new ArrayList<ScoreNoteEvent>();
        for(int m=0;m<3;m++) {
            bars.add(new MeasureRegion(m/3f,(m+1)/3f,0,1));
            for (int left:new int[]{35,280}) {
                for(int x=left;x<=left+150;x+=30)
                    notes.add(new ScoreNoteEvent(m,x/500f,4,0,2,136f/H,false,0,1,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0));
                for (int y=78;y<83;y++) for (int x=left;x<=left+150;x++) {
                    gray[y*W+500*m+x]=0;
                    if (two) gray[(y+11)*W+500*m+x]=0;
                }
            }
        }
        var score=new ScorePageInterpretation(bars,notes);
        return CompoundRailPackets.apply(score,inherited?new ScoreMeterChange(0,3,4):null,gray,W,H,List.of(
                new PlayingTechniqueDetector.Staff(112,160,12,0,2),
                new PlayingTechniqueDetector.Staff(240,288,12,1,2)));
    }

    @Test public void repeatedSixesHaveTwoDottedBeats() {
        var score=read(true,false);
        assertEquals(List.of(new ScoreMeterChange(0,6,8)),score.meterChanges());
        var row=score.notes().subList(0,12);
        assertEquals(2,row.get(11).beamCount());
        var result=new java.util.IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        CompoundRailPackets.place(row,result);
        assertEquals(12,result.size());
        assertEquals(1.5,result.get(row.get(6)).onset(),0);
        assertEquals(2.75,result.get(row.get(11)).onset(),0);
    }

    @Test public void singleRailAndInheritedMeterVeto() {
        assertTrue(read(true,true).meterChanges().isEmpty());
        assertTrue(read(false,false).meterChanges().isEmpty());
    }
    private int mirrored(boolean aligned) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int lane : new int[]{0,1}) {
            for (float at : new float[]{.10f,.35f,.54f,.82f}) {
                int flag = at==.35f || at==.82f ? 1 : 0;
                float x = !aligned && lane==1 ? at-.09f : at;
                for (int step : new int[]{2,6})
                    notes.add(new ScoreNoteEvent(0,x,step,lane,4,.2f,false,0,flag,
                            ScoreNoteEvent.ACCIDENTAL_FROM_KEY,flag==1?0:1));
            }
        }
        for (int j=0; j<12; j++)
            notes.add(new ScoreNoteEvent(0,.1f+j*.07f,4,2,4,.7f,false,0,2,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0));
        var out = new java.util.IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        CompoundRailPackets.place(notes,out);
        if (aligned) {
            assertEquals(1.5,out.get(notes.get(4)).onset(),0);
            assertEquals(.5,out.get(notes.get(6)).duration(),0);
        }
        return out.size();
    }

    @Test public void independentUpperPartsRequireSharedAttacks() {
        assertEquals(28,mirrored(true));
        assertEquals(12,mirrored(false));
    }
}
