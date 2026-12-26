// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import org.junit.Test;
import static org.junit.Assert.*;

public class ParallelManuscriptLanesTest {
    private ScorePageInterpretation score(boolean omitFinalOwner) {
        var notes=new ArrayList<ScoreNoteEvent>();
        var origins=new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        var columns=new ArrayList<ScoreBeamSource.Column>();
        for(int i=0;i<9;i++) {
            notes.add(new ScoreNoteEvent(0,.1f+i*.09f,6,1,4,.4f,false).withBeamAndStem(i>=7?2:1,-1,0));
            var anchor=new ScoreBeamSource.Anchor(0,i);
            columns.add(new ScoreBeamSource.Column(List.of(anchor)));
            origins.add(omitFinalOwner && i==8?Optional.empty():Optional.of(anchor));
        }
        var groups=List.of(new ScoreBeamSource.Group("parallel-rail-0-0-1-0",columns.subList(0,4),List.of(1,1,1),List.of()),
                new ScoreBeamSource.Group("parallel-rail-0-0-1-4",columns.subList(4,9),List.of(1,1,1,3),List.of()));
        return new ScorePageInterpretation(List.of(new MeasureRegion(.04f,.93f,.2f,.8f)),notes)
                .withBeamSource(new ScoreBeamSource(groups,List.of(),origins));
    }

    @Test public void twoCompleteRailsShareTheDupleClock() {
        var score=score(false);
        var clock=new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        ParallelManuscriptLanes.place(score,clock);
        assertEquals(9,clock.size());
        assertEquals(new GrandStaffPulseClock.Placement(2,.5,4),clock.get(score.notes().get(4)));
        assertEquals(new GrandStaffPulseClock.Placement(3.75,.25,4),clock.get(score.notes().get(8)));
    }

    @Test public void unresolvedOwnerRejectsTheLaneClock() {
        var clock=new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        ParallelManuscriptLanes.place(score(true),clock);
        assertTrue(clock.isEmpty());
    }

    private static final int W=576,H=484;
    private byte[] ink;
    private final List<PlayingTechniqueDetector.Staff> staves=List.of(
            new PlayingTechniqueDetector.Staff(50,114,16,0,3),
            new PlayingTechniqueDetector.Staff(210,274,16,1,3),
            new PlayingTechniqueDetector.Staff(370,434,16,2,3));

    private void fill(int x,int y,int width,int height,int tone) {
        for(int v=y;v<y+height;v++) java.util.Arrays.fill(ink,v*W+x,v*W+x+width,(byte)tone);
    }

    private int column(int n) { return 175+42*n+(n>=4?28:0); }

    private ScorePageInterpretation print(boolean alias,boolean changedPitch) {
        ink=new byte[W*H];
        java.util.Arrays.fill(ink,(byte)240);
        var notes=new ArrayList<ScoreNoteEvent>();
        int[] heights={6,8,4,6,5,7,6,8};
        for(int staff=0;staff<2;staff++) {
            int top=50+160*staff;
            for(int j=0;j<5;j++) fill(130,top+16*j,440,1,145);
            for(int i=0;i<8;i++) {
                int x=column(i),step=heights[i]+(changedPitch && i==1 && staff==1 ? -2:0);
                int y=top+(8-step)*8;
                fill(x-6,y-6,13,13,50);
                fill(x+1,y,3,top+64-y,45);
                if(i==1 && staff==1) continue;
                var note=new ScoreNoteEvent(1,(x-130)/440f,step,staff,3,y/(float)H,false,0,i==3?2:1);
                notes.add(alias && staff==1 && i==2?note.withLeadingRest(.25f):note);
            }
            for(int start:new int[]{0,4}) fill(column(start)+1,top+60,129,8,50);
        }
        var page=new ScorePageInterpretation(List.of(new MeasureRegion(0,130f/W,.02f,.98f),
                new MeasureRegion(130f/W,570f/W,.02f,.98f)),notes);
        return !alias?page:page.withRests(List.of(new ScoreRestEvent(1,(column(1)-130)/440f,
                226f/H,46f/H,1,3))).withClockContextSource(page.clockContextSource().withRestCount(1));
    }

    private ScorePageInterpretation decode(ScorePageInterpretation score,byte[] raw) {
        return ParallelManuscriptLanes.apply(score,ink,raw,W,H,staves,0);
    }

    @Test public void parallelGroupsMustHaveTwoPlanesAndMatchingIntervals() {
        var input=print(false,false);
        var result=decode(input,ink.clone());
        assertEquals(16,result.notes().size());
        assertEquals(4,result.beamSource().groups().size());
        var clock=new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        ParallelManuscriptLanes.place(result,clock);
        assertEquals(16,clock.size());
        assertTrue(clock.values().stream().allMatch(p -> p.duration()==.5));
        assertSame(input,decode(input,ink));
        byte[] blank=new byte[ink.length];
        java.util.Arrays.fill(blank,(byte)255);
        assertSame(input,decode(input,blank));
        input=print(false,true);
        assertSame(input,decode(input,ink.clone()));
    }

    @Test public void restFootprintNeedsAStemOnlyOnBothPlanes() {
        var input=print(true,false);
        var result=decode(input,ink.clone());
        assertEquals(16,result.notes().size());
        assertTrue(result.rests().isEmpty());
        assertTrue(result.notes().stream().allMatch(n -> n.leadingRestBeats()==0));
        fill(column(1)-8,225,16,4,60);
        assertSame(input,decode(input,ink.clone()));
    }

    @Test public void rawBranchAndCompetingRestVetoRecovery() {
        var input=print(false,false);
        byte[] prepared=ink.clone();
        fill(column(4),50+46,125,7,50);
        byte[] raw=ink;
        ink=prepared;
        assertSame(input,decode(input,raw));
        input=print(true,false);
        var off=input.withRests(List.of(new ScoreRestEvent(1,.46f,226f/H,46f/H,1,3)));
        assertSame(off,decode(off,ink.clone()));
        input=print(false,false).withMeterChanges(List.of(new ScoreMeterChange(1,3,4)));
        assertSame(input,decode(input,ink.clone()));
    }
}
