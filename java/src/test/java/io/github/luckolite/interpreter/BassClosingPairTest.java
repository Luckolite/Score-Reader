// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class BassClosingPairTest {
    private ScorePageInterpretation read(int rails, boolean firstBeam) {
        int w=600,h=340;
        byte[] gray=new byte[w*h];
        Arrays.fill(gray,(byte)255);
        var notes=new ArrayList<ScoreNoteEvent>();
        var bars=new ArrayList<MeasureRegion>();
        for (int m=0;m<2;m++) {
            bars.add(new MeasureRegion(m*.5f,(m+1)*.5f,0,1));
            for (int x : new int[]{36,170,240}) for(int step : new int[]{4,6})
                notes.add(new ScoreNoteEvent(m,x/300f,step,1,2,(248-(step-4)*7f)/h,false,0,
                        x==36 ? 1 : 0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,x==36 ? 0 : 1));
            for (int x=firstBeam ? 36 : 170;x<=240;x++) for (int y=286;y<293;y++)
                for (int rail=0;rail<rails;rail++) gray[(y+rail*15)*w+m*300+x]=0;
        }
        return BassClosingPair.apply(new ScorePageInterpretation(bars,notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,2,4))),gray,w,h,List.of(
                        new PlayingTechniqueDetector.Staff(58,114,14,0,2),
                        new PlayingTechniqueDetector.Staff(220,276,14,1,2)));
    }

    @Test public void closingBeamControlsRepeatedBassChords() {
        var row=read(1,false).notes().subList(0,6);
        var plan=new java.util.IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        BassClosingPair.place(row,plan);
        assertEquals(6,plan.size());
        assertEquals(1,plan.get(row.get(0)).duration(),0);
        assertEquals(1.5,plan.get(row.get(5)).onset(),0);
        assertEquals(.5,plan.get(row.get(5)).duration(),0);
    }

    @Test public void continuousAndDoubleBeamsArePreserved() {
        assertEquals(1,read(1,true).notes().get(0).beamCount());
        assertEquals(1,read(2,false).notes().get(0).beamCount());
        assertEquals(1,read(0,false).notes().get(0).beamCount());
    }
    private List<ScoreNoteEvent> upper(boolean doubleFirst) {
        int w=600,h=340;
        byte[] gray=new byte[w*h];
        Arrays.fill(gray,(byte)255);
        var notes=new ArrayList<ScoreNoteEvent>();
        var bars=new ArrayList<MeasureRegion>();
        for (int m=0;m<2;m++) {
            bars.add(new MeasureRegion(m*.5f,(m+1)*.5f,0,1));
            for (int x : new int[]{35,90,128,170,205,240,275}) {
                notes.add(new ScoreNoteEvent(m,x/300f,4,0,2,86f/h,false,0,1,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0));
                if (x==35 || x==170 || x==240) for (int step : new int[]{4,6})
                    notes.add(new ScoreNoteEvent(m,x/300f,step,1,2,(248-(step-4)*7f)/h,false,0,0,
                            ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1));
            }
            for(int x=35;x<=275;x++) for(int y=112;y<=118;y++) {
                if(x>=170 || x<=128) gray[y*w+x+300*m]=0;
                if(x>=170 || x<=128 && (x>=90 || doubleFirst)) gray[(y-14)*w+x+300*m]=0;
            }
            for (int x=170;x<=240;x++) for(int y=286;y<293;y++) gray[y*w+m*300+x]=0;
        }
        var score=BassClosingPair.apply(new ScorePageInterpretation(bars,notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,2,4))),gray,w,h,List.of(
                        new PlayingTechniqueDetector.Staff(58,114,14,0,2),
                        new PlayingTechniqueDetector.Staff(220,276,14,1,2)));
        return score.notes().subList(0,13);
    }

    @Test public void secondaryBandsMustCompleteTwoBeats() {
        var row=upper(false);
        var plan=new java.util.IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        BassClosingPair.place(row,plan);
        assertEquals(13,plan.size());
        assertEquals(.5,plan.get(row.get(0)).duration(),0);
        assertEquals(1.75,plan.get(row.get(12)).onset(),0);
        assertEquals(1,upper(true).get(12).beamCount());
    }
}
