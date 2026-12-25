// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class SharedEighthRailTest {
    private ScorePageInterpretation read(int rails, boolean isolated) {
        int w=600,h=340;
        byte[] gray=new byte[w*h];
        Arrays.fill(gray,(byte)255);
        var notes=new ArrayList<ScoreNoteEvent>();
        var bars=new ArrayList<MeasureRegion>();
        for (int m=0;m<2;m++) {
            bars.add(new MeasureRegion(m*.5f,(m+1)*.5f,0,1));
            for (int x : new int[]{36,110,183,255}) {
                notes.add(new ScoreNoteEvent(m,x/300f,4,0,2,86f/h,false,0,2,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0));
                notes.add(new ScoreNoteEvent(m,x/300f,4,1,2,248f/h,false,0,0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1));
            }
            if (isolated && m==1) continue;
            for (int x=36;x<=255;x++) for (int y=43;y<50;y++)
                for (int rail=0;rail<rails;rail++) gray[(y+rail*15)*w+m*300+x]=0;
        }
        return SharedEighthRail.apply(new ScorePageInterpretation(bars,notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,2,4))),gray,w,h,List.of(
                        new PlayingTechniqueDetector.Staff(58,114,14,0,2),
                        new PlayingTechniqueDetector.Staff(220,276,14,1,2)));
    }

    @Test public void continuousBeamRequiresRepeatedAlignedColumns() {
        var row=read(1,false).notes().subList(0,8);
        assertTrue(row.stream().allMatch(n -> n.beamCount()==1));
        var plan=new java.util.IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        SharedEighthRail.place(row,plan);
        assertEquals(8,plan.size());
        assertEquals(1.5,plan.get(row.get(7)).onset(),0);
    }

    @Test public void preserveSecondBeamAndIncompleteSupport() {
        assertEquals(2,read(2,false).notes().get(0).beamCount());
        assertEquals(2,read(1,true).notes().get(0).beamCount());
        assertEquals(2,read(0,false).notes().get(0).beamCount());
    }
    private ScorePageInterpretation dotted(boolean slash, boolean shaft) {
        int w=600,h=340;
        byte[] gray=new byte[w*h];
        Arrays.fill(gray,(byte)255);
        var notes=new ArrayList<ScoreNoteEvent>();
        var bars=new ArrayList<MeasureRegion>();
        for(int m=0;m<2;m++) {
            bars.add(new MeasureRegion(m*.5f,(m+1)*.5f,0,1));
            for (int x:new int[]{36,110,183,255}) {
                if (x==36 || x==255) for (int step:new int[]{2,4})
                    notes.add(new ScoreNoteEvent(m,x/300f,step,0,2,86f/h,false,x==36 ? 1:0,0,
                            ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1));
                var n=new ScoreNoteEvent(m,x/300f,4,1,2,230f/h,false,0,1,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0)
                        .withStemDirection(-1);
                if (x==110 || x==183) n=n.withArticulations(NoteOrnament.GRACE | (slash ? NoteOrnament.GRACE_SLASH : 0));
                notes.add(n);
                for(int i=x-5;i<=x+5;i++)for(int j=226;j<=234;j++)gray[j*w+300*m+i]=0;
                if(shaft) for(int y=230;y<=271;y++)gray[y*w+300*m+x-5]=0;
            }
            for(int x=32;x<=255;x++)for(int y=266;y<273;y++)gray[y*w+300*m+x]=0;
        }
        return SharedEighthRail.apply(new ScorePageInterpretation(bars,notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,2,4))),gray,w,h,List.of(
                        new PlayingTechniqueDetector.Staff(58,114,14,0,2),
                        new PlayingTechniqueDetector.Staff(202,258,14,1,2)));
    }

    @Test public void onlySolidUnslashedNotesUnderCompleteDottedVoiceRecover() {
        var row=dotted(false,true).notes().subList(0,8);
        assertFalse(ScoreNoteTiming.grace(row.get(3)));
        assertTrue(ScoreNoteTiming.grace(dotted(true,true).notes().get(3)));
        assertTrue(ScoreNoteTiming.grace(dotted(false,false).notes().get(3)));
        var plan=new java.util.IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        SharedEighthRail.place(row,plan);
        assertEquals(8,plan.size());
        assertEquals(1.5,plan.get(row.get(0)).duration(),0);
        assertEquals(.5,plan.get(row.get(3)).onset(),0);
    }
}
