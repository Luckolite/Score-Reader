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
    private ScorePageInterpretation aligned(boolean realDot) {
        return aligned(realDot,false,false);
    }

    private ScorePageInterpretation aligned(boolean realDot,boolean core,boolean symbol) {
        int w=760,h=420;
        var labels=new byte[w*h];
        var gray=new byte[w*h];
        Arrays.fill(gray,(byte)255);
        var notes=new ArrayList<ScoreNoteEvent>();
        var bars=new ArrayList<MeasureRegion>();
        for (int m=0;m<2;m++) {
            bars.add(new MeasureRegion(m*.5f,(m+1)*.5f,0,1));
            for (int x:new int[]{52,178,304}) {
                notes.add(new ScoreNoteEvent(m,x/380f,4,0,2,100f/h,false,0,x==178 ? 1:0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY,x==178 ? 0:1));
                notes.add(new ScoreNoteEvent(m,x/380f,6,1,2,306f/h,false,x==52 ? 1:0,x==52 ? 1:0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY,x==52 ? 0:1));
                if (x==304) notes.add(new ScoreNoteEvent(m,x/380f,2,0,2,114f/h,false,0,0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1));
            }
            for(int u=174;u<=182;u++) for(int v=109;v<=119;v++) {
                if(core) gray[v*w+380*m+u]=0;
                if(symbol) labels[v*w+380*m+u]=OmrMeasurePostProcessor.SYMBOL;
            }
            if (realDot) for(int x=67;x<=70;x++) for(int y=301;y<=304;y++) gray[y*w+380*m+x]=0;
        }
        return TripleBassWitness.apply(new ScorePageInterpretation(bars,notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,3,4))),labels,gray,w,h,List.of(
                        new PlayingTechniqueDetector.Staff(72,128,14,0,2),
                        new PlayingTechniqueDetector.Staff(292,348,14,1,2)));
    }

    @Test public void repeatedArmsRequireAbsentDotCore() {
        var row=aligned(false).notes().subList(0,7);
        assertEquals(0,row.get(1).augmentationDots());
        var plan=new java.util.IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        assertTrue(TripleBassWitness.place(row,plan));
        assertEquals(2,plan.get(row.get(6)).onset(),0);
        assertEquals(1,aligned(true).notes().get(1).augmentationDots());
    }

    @Test public void parallelStackNeedsInkAndSymbolAtMatchingPitch() {
        var score=aligned(false,true,true);
        assertEquals(16,score.notes().size());
        assertEquals(16,score.clockContextSource().noteCount());
        assertEquals(14,aligned(false,false,true).notes().size());
        assertEquals(14,aligned(false,true,false).notes().size());
        assertEquals(14,aligned(true,true,true).notes().size());
    }
    private ScorePageInterpretation ledgerRun(boolean secondHead, boolean rail) {
        int w=760,h=420;
        var labels=new byte[w*h];
        var gray=new byte[w*h];
        Arrays.fill(gray,(byte)255);
        var notes=new ArrayList<ScoreNoteEvent>();
        var bars=new ArrayList<MeasureRegion>();
        for (int m=0;m<2;m++) {
            bars.add(new MeasureRegion(m*.5f,(m+1)*.5f,0,1));
            for (int x:new int[]{52,115,178,304,367}) {
                boolean high=x==115;
                notes.add(new ScoreNoteEvent(m,x/380f,high ? 10:4,0,2,(high ? 58f:100f)/h,false,0,1,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0).withStemDirection(-1));
                if(x==52 || x==178 || x==304)
                    notes.add(new ScoreNoteEvent(m,x/380f,6,1,2,306f/h,false,x==52 ? 1:0,0,
                            ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1));
            }
            for(int u=52;u<=367;u++) for(int v=135;v<141;v++)
                if(rail || u<178 || u>=304) gray[v*w+380*m+u]=0;
            for(int center:new int[]{115,241}) for(int u=center-12;u<=center+12;u++)
                for(int v=55;v<=61;v++) gray[v*w+380*m+u]=0;
            for(int u=110;u<=120;u++) for(int v=40;v<=49;v++) {
                gray[v*w+380*m+u]=0;
                if(secondHead) labels[v*w+380*m+u]=OmrMeasurePostProcessor.NOTEHEAD;
            }
            for(int u=237;u<=245;u++) for(int v=53;v<=63;v++) {
                gray[v*w+380*m+u]=0;
                labels[v*w+380*m+u]=OmrMeasurePostProcessor.SYMBOL;
            }
        }
        return TripleBassWitness.apply(new ScorePageInterpretation(bars,notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,3,4))),labels,gray,w,h,List.of(
                        new PlayingTechniqueDetector.Staff(72,128,14,0,2),
                        new PlayingTechniqueDetector.Staff(292,348,14,1,2)));
    }

    @Test public void ledgerNeedsAnIndependentPeerAndUnbrokenBeam() {
        var score=ledgerRun(true,true);
        assertEquals(18,score.notes().size());
        assertEquals(11,score.notes().get(2).staffStep());
        assertEquals(10,score.notes().get(5).staffStep());
        assertEquals(16,ledgerRun(true,false).notes().size());
        assertEquals(16,ledgerRun(false,true).notes().size());
    }
}
