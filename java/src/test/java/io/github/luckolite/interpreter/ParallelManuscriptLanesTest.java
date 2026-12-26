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

    private ScorePageInterpretation pulse(boolean separate) {
        ink=new byte[W*H];
        java.util.Arrays.fill(ink,(byte)240);
        var notes=new ArrayList<ScoreNoteEvent>();
        int[] heights={6,8,4,6,5,7,6,8,7};
        for (int staff:new int[]{0,2}) {
            int top=50+160*staff;
            for (int j=0;j<5;j++) fill(130,top+16*j,440,1,145);
            for (int i=0;i<9;i++) {
                int x=column(i),step=heights[i],y=top+(8-step)*8;
                fill(x-6,y-6,13,13,50);
                fill(x+1,y,3,top+64-y,45);
                if (i==3 && staff==2 || !separate && staff==0 && i==0) continue;
                var note=new ScoreNoteEvent(1,(x-130)/440f,step,staff,3,y/(float)H,false,0,i>=7?2:1);
                notes.add(staff==0 && i==(separate?0:1)?note.withLeadingRest(separate?1:.5f):note);
            }
            fill(column(0)+1,top+60,129,8,50);
            fill(column(4)+1,top+60,171,8,50);
            fill(column(7)+1,top+47,45,7,50);
        }
        notes.add(new ScoreNoteEvent(1,.12f,5,1,3,.48f,false).withBeamDotsAndStem(0,0,-1,2));
        notes.add(new ScoreNoteEvent(1,.55f,4,1,3,.50f,false).withBeamDotsAndStem(0,1,-1,1));
        notes.add(new ScoreNoteEvent(1,.87f,3,1,3,.52f,false).withBeamDotsAndStem(1,0,-1,0));
        var page=new ScorePageInterpretation(List.of(new MeasureRegion(0,130f/W,.02f,.98f),
                new MeasureRegion(130f/W,570f/W,.02f,.98f)),notes);
        return page.withRests(List.of(new ScoreRestEvent(1,separate?.02f:(column(0)-130)/440f,66f/H,
                18f/H,0,3,separate?1:.5))).withClockContextSource(page.clockContextSource().withRestCount(1));
    }

    @Test public void openingHeadNeedsRegisteredBodyAndClosedPartner() {
        var input=pulse(false);
        var result=decode(input,ink.clone());
        assertEquals(21,result.notes().size());
        assertTrue(result.rests().isEmpty());
        assertEquals(4,result.beamSource().groups().size());
        assertTrue(result.notes().stream().allMatch(n -> n.leadingRestBeats()==0));
        byte[] copy=ink.clone();
        fill(column(0)-6,60,13,13,230);
        byte[] raw=ink;
        ink=copy;
        assertSame(input,decode(input,raw));
        var off=input.withRests(List.of(new ScoreRestEvent(1,.19f,66f/H,18f/H,0,3,.5)));
        assertSame(off,decode(off,ink.clone()));
    }

    @Test public void cancellationTailMustBelongToBothRasters() {
        var page=pulse(true);
        var rest=new ScoreRestEvent(1,(150-130)/440f,82f/H,48f/H,0,3,1);
        var input=page.withRests(List.of(rest));
        byte[] plain=ink.clone();
        fill(145,34,2,39,35);
        fill(154,59,2,40,35);
        fill(145,59,11,3,35);
        fill(145,70,11,3,35);
        var result=decode(input,ink.clone());
        assertTrue(result.rests().isEmpty());
        assertEquals(4,result.beamSource().groups().size());
        assertTrue(result.notes().stream().allMatch(n -> n.leadingRestBeats()==0));
        assertEquals(input.rests(),decode(input,plain).rests());
        assertEquals(page.rests(),decode(page,ink.clone()).rests());
        fill(154,34,2,25,35);
        assertEquals(input.rests(),decode(input,ink.clone()).rests());
    }

    @Test public void detachedBendAndCurvingDownstemsRequireAPulseAndBothRasters() {
        ink=new byte[W*H];
        java.util.Arrays.fill(ink,(byte)245);
        var notes=new ArrayList<ScoreNoteEvent>();
        for (int i=0;i<4;i++) {
            int x=196+100*i;
            notes.add(new ScoreNoteEvent(1,(x-130)/440f,4,0,3,82f/H,false,0,0,2,1));
        }
        notes.add(new ScoreNoteEvent(1,.12f,4,2,3,402f/H,false));
        notes.add(new ScoreNoteEvent(1,366/440f,6,1,3,226f/H,false,0,0,2,1)
                .withStemDirection(-1).withLeadingRest(.75f));
        var bars=List.of(new MeasureRegion(0,130f/W,0,1),new MeasureRegion(130f/W,570f/W,0,1));
        var rests=List.of(new ScoreRestEvent(1,66/440f,250f/H,48f/H,1,3,.25),
                new ScoreRestEvent(1,266/440f,226f/H,20f/H,1,3,.5));
        var page=new ScorePageInterpretation(bars,notes);
        var input=page.withRests(rests).withClockContextSource(page.clockContextSource().withRestCount(2));
        for (int j=0;j<5;j++) fill(130,210+16*j,440,1,145);
        for (int x:new int[]{296,396,496}) {
            fill(x-6,220,13,13,43);
            fill(x,226,3,48,42);
        }
        var clear=ink.clone();
        for (int y=226;y<=273;y++) {
            int offset=y<246?246-y:(y-246)*2/3;
            int width=y<251?10:4;
            fill(190+offset-width/2,y,width,1,44);
        }
        var out=decode(input,ink.clone());
        assertEquals(8,out.notes().size());
        assertEquals(1,out.rests().size());
        assertEquals(1,out.rests().get(0).durationBeats(),0);
        assertSame(input,decode(input,clear));
        var good=ink.clone();
        fill(340,222,10,12,45);
        assertSame(input,decode(input,good));
        assertSame(input,decode(input,ink.clone()));
        ink=good.clone();
        fill(287,244,36,15,245);
        assertSame(input,decode(input,good));
        ink=good;
        notes.remove(0);
        var unconfirmed=new ScorePageInterpretation(bars,notes);
        unconfirmed=unconfirmed.withRests(rests).withClockContextSource(unconfirmed.clockContextSource().withRestCount(2));
        assertSame(unconfirmed,decode(unconfirmed,ink.clone()));
    }

    @Test public void independentOpeningMarkKeepsItsOwnPartUnchanged() {
        var input=pulse(true);
        var result=decode(input,ink.clone());
        assertEquals(21,result.notes().size());
        assertEquals(input.rests(),result.rests());
        assertEquals(2,result.beamSource().groups().size());
        assertEquals(input.notes().stream().filter(n -> n.staffIndex()==0).toList(),
                result.notes().stream().filter(n -> n.staffIndex()==0).toList());
    }

    @Test public void neighboringDuplePartCanConfirmAnInsetDownbeat() {
        var part=List.of(new ScoreNoteEvent(2,.15f,5,1,3,.5f,false,0,0,2,1),
                new ScoreNoteEvent(2,.4f,6,1,3,.5f,false,0,1),
                new ScoreNoteEvent(2,.7f,4,1,3,.5f,false,0,1));
        var groups=ScoreNoteTiming.rhythmGroups(part);
        var notes=new ArrayList<>(part);
        notes.add(new ScoreNoteEvent(3,.07f,3,1,3,.5f,false,0,1));
        notes.add(new ScoreNoteEvent(2,.159f,5,2,3,.82f,false,0,0,2,1));
        notes.add(new ScoreNoteEvent(2,.4f,5,2,3,.82f,false,0,0,2,1));
        double[] lengths={1,.5,.5};
        assertFalse(ScoreWrittenVoiceClocks.startsAtBarline(part.get(0),notes,groups,lengths,4,.15f));
        notes.add(new ScoreNoteEvent(2,.66f,3,2,3,.82f,false,0,0,2,2));
        assertTrue(ScoreWrittenVoiceClocks.startsAtBarline(part.get(0),notes,groups,lengths,4,.15f));
        notes.set(4,notes.get(4).withLeadingRest(.25f));
        assertFalse(ScoreWrittenVoiceClocks.startsAtBarline(part.get(0),notes,groups,lengths,4,.15f));
    }

    private ScorePageInterpretation varied(List<Integer> links,boolean wrongPitch) {
        ink=new byte[W*H];
        java.util.Arrays.fill(ink,(byte)240);
        var notes=new ArrayList<ScoreNoteEvent>();
        for (int staff=0;staff<2;staff++) {
            int top=50+160*staff;
            for (int j=0;j<5;j++) fill(130,top+16*j,440,1,145);
            int x=162;
            for (int j=0;j<=links.size();j++) {
                int level=ScriptRailGroups.level(links,j),step=6+(staff==1 && j==2 && wrongPitch?2:0);
                int y=top+(8-step)*8;
                fill(x-6,y-6,13,13,50);
                fill(x+1,y,3,top+64-y,45);
                if (staff==0 || j!=5) {
                    var note=new ScoreNoteEvent(1,(x-130)/440f,step,staff,3,y/(float)H,false,0,level);
                    notes.add(staff==0?note.withStemDirection(-1):j>=3?note.withBeamAndStem(0,0,1):note);
                }
                if (j==links.size()) break;
                int bridge=links.get(j);
                if (bridge>0) fill(x+1,top+60,37,8,50);
                if (bridge==2) fill(x+1,top+47,37,7,50);
                x+=bridge==0?58:34;
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,130f/W,.02f,.98f),
                new MeasureRegion(130f/W,570f/W,.02f,.98f)),notes);
    }

    @Test public void mixedRailLengthsAndReversedSecondaryPairsKeepTheirOwnTime() {
        for (var links:List.of(List.of(1,2,0,1,0,1,1,1),List.of(1,0,1,1,1,0,2,1),
                List.of(2,1,0,1,2,0,1,1,1))) {
            var input=varied(links,false);
            var result=decode(input,ink.clone());
            assertEquals(links.toString(),2*(links.size()+1),result.notes().size());
            assertEquals(3,result.beamSource().groups().size());
            var clock=new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
            ParallelManuscriptLanes.place(result,clock);
            double cursor=0;
            var repaired=result.notes().stream().filter(n -> n.staffIndex()==1).toList();
            for (int j=0;j<repaired.size();j++) {
                int depth=ScriptRailGroups.level(links,j);
                assertEquals(depth,repaired.get(j).beamCount());
                double duration=depth==2?.25:.5;
                assertEquals(new GrandStaffPulseClock.Placement(cursor,duration,4),clock.get(repaired.get(j)));
                cursor+=duration;
            }
            assertEquals(4,cursor,0);
        }
    }

    @Test public void incompleteRawRailOrConflictingContourCannotBorrowAPart() {
        var links=List.of(1,2,0,1,0,1,1,1);
        var input=varied(links,true);
        assertSame(input,decode(input,ink.clone()));
        input=varied(links,false);
        byte[] prepared=ink.clone();
        fill(200,257,28,7,240);
        byte[] source=ink;
        ink=prepared;
        assertSame(input,decode(input,source));
    }

    @Test public void anUnmatchedBodyOrRealTerminalRestVetoesTheRepair() {
        var page=varied(List.of(1,2,0,1,0,1,1,1),false);
        var notes=new ArrayList<>(page.notes());
        int end=notes.size()-1;
        notes.set(end,notes.get(end).withFollowingRest(.5f));
        notes.add(end,new ScoreNoteEvent(1,(351-130)/440f,7,1,3,218f/H,false,0,0,2,1));
        notes.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var base=new ScorePageInterpretation(page.measures(),notes);
        var input=base.withRests(List.of(new ScoreRestEvent(1,420f/440,247f/H,24f/H,1,3,.5)))
                .withClockContextSource(base.clockContextSource().withRestCount(1));
        var result=decode(input,ink.clone());
        assertEquals(3,result.beamSource().groups().size());
        assertTrue(result.rests().isEmpty());
        assertEquals(18,result.notes().size());
        var blank=ink.clone();
        fill(548,240,5,12,60);
        assertSame(input,decode(input,ink.clone()));
        ink=blank;
        fill(348,215,7,7,65);
        assertSame(input,decode(input,ink.clone()));
    }
    private ScorePageInterpretation dotted(List<Integer> tail,boolean mark) {
        ink=new byte[W*H];
        java.util.Arrays.fill(ink,(byte)240);
        var notes=new ArrayList<ScoreNoteEvent>();
        for (int j=0;j<5;j++) fill(130,210+j*16,440,1,145);
        int x=175;
        for (int j=0;j<=tail.size()+1;j++) {
            int step=6+(j%3), y=210+(8-step)*8;
            fill(x-6,y-6,13,13,50);
            fill(x+1,y,3,274-y,45);
            int depth=j==0?0:ScriptRailGroups.level(tail,j-1);
            if (j!=2 && j!=4) notes.add(new ScoreNoteEvent(1,(x-130)/440f,step,1,3,y/(float)H,
                    false,0,j==1?3:depth,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,j==0?1:0));
            if (j==0) {
                if (mark) fill(x+51,y-3,6,6,45);
                x+=92;
                continue;
            }
            int bridge=j<=tail.size()?tail.get(j-1):0;
            if (bridge>0) fill(x+1,270,36,8,50);
            if (bridge==2) fill(x+1,257,36,7,50);
            x+=bridge==0?48:34;
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,130f/W,.02f,.98f),
                new MeasureRegion(130f/W,570f/W,.02f,.98f)),notes);
    }

    @Test public void separatedDotAndBeamsMustCloseOnTheSameClock() {
        for (var tail:List.of(List.of(2,0,1,1,1),List.of(2,0,1,0,2,1),List.of(2,0,1,2,0,1))) {
            var page=dotted(tail,true);
            var result=decode(page,ink.clone());
            assertEquals(tail.toString(),tail.size()+2,result.notes().size());
            assertEquals(1,result.notes().get(0).augmentationDots());
            double duration=0;
            for (var n:result.notes()) duration+=ScoreNoteTiming.writtenDurationBeats(n);
            assertEquals(4,duration,0);
        }
    }

    @Test public void rejectMissingDotThirdRailOrIncompleteTail() {
        var tail=List.of(2,0,1,1,1);
        dotted(tail,false);
        var source=ink.clone();
        var page=dotted(tail,true);
        assertSame(page,decode(page,source));
        var prepared=ink.clone();
        fill(268,244,36,7,50);
        source=ink;
        ink=prepared;
        assertSame(page,decode(page,source));
        page=dotted(List.of(2,0,1,1),true);
        assertSame(page,decode(page,ink.clone()));

    }

    @Test public void restMustBelongToRestoredHeadAndPrecedingNote() {
        var page=dotted(List.of(2,0,1,1,1),true);
        var notes=new ArrayList<>(page.notes());
        notes.set(1,notes.get(1).withFollowingRest(.5f));
        var marked=new ScorePageInterpretation(page.measures(),notes);
        var rest=new ScoreRestEvent(1,171f/440,210f/H,20f/H,1,3,.5);
        var aliased=marked.withRests(List.of(rest)).withClockContextSource(marked.clockContextSource().withRestCount(1));
        assertTrue(decode(aliased,ink.clone()).rests().isEmpty());
        var voice=new ScoreClockContextSource.VoiceGroup(1,1,3,"alto",0,ScoreClockContextSource.GroupKind.REST,
                List.of(),List.of(0),"","test",ScoreClockContextSource.Status.OBSERVATION);
        var context=new ScoreClockContextSource(ScoreClockContextSource.Origin.unavailable(),notes.size(),2,1,
                List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of(voice),List.of(),List.of());
        var owned=aliased.withClockContextSource(context);
        assertSame(owned,decode(owned,ink.clone()));
        var separate=aliased.withRests(List.of(new ScoreRestEvent(1,198f/440,210f/H,20f/H,1,3,.5)));
        assertSame(separate,decode(separate,ink.clone()));
        var wrongOwner=page.withRests(List.of(rest)).withClockContextSource(page.clockContextSource().withRestCount(1));
        assertSame(wrongOwner,decode(wrongOwner,ink.clone()));
        var otherMeter=page.withMeterChanges(List.of(new ScoreMeterChange(1,3,4)));
        assertSame(otherMeter,decode(otherMeter,ink.clone()));
    }
    private ScorePageInterpretation divided(int x,boolean split,boolean last) {
        ink=new byte[W*H];
        java.util.Arrays.fill(ink,(byte)240);
        var notes=new ArrayList<ScoreNoteEvent>();
        for (int k=0;k<5;k++) fill(130,210+16*k,440,1,145);
        int q=last?298:480;
        for (int p:new int[]{175,219,q}) {
            int y=p==175?186:p==219?194:218;
            fill(p-6,y-6,13,13,50);
            fill(p+1,y,3,64,50);
            if (p==219) {
                fill(p-18,193,38,3,55);
                continue;
            }
            notes.add(new ScoreNoteEvent(1,(p-130)/440f,p==175?11:7,1,3,y/(float)H,false,0,p==175?2:1));
        }
        fill(176,245,46,8,50);
        for (int v=-13;v<=13;v++) for (int u=-15;u<=15;u++) {
            int rr=4*u*u+5*v*v;
            if (rr<860 && rr>210) fill(x+u,194+v,1,1,50);
        }
        fill(x-22,192,46,5,50);
        fill(x+9,194,3,64,50);
        if (split) {
            notes.add(new ScoreNoteEvent(1,(x-130)/440f,9,1,3,201f/H,false,0,0,2,4));
            notes.add(new ScoreNoteEvent(1,(x-129)/440f,11,1,3,187f/H,false,0,0,2,1));
        }
        notes.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,130f/W,.02f,.98f),
                new MeasureRegion(130f/W,570f/W,.02f,.98f)),notes);
    }

    @Test public void continuousLedgerAcrossOpenOvalAndMissingBeamedHead() {
        for (boolean split:new boolean[]{false,true}) for (boolean last:new boolean[]{false,true}) {
            var page=divided(last?435:338,split,last);
            var result=decode(page,ink.clone());
            assertNotSame(page,result);
            assertEquals(4,result.notes().size());
            assertEquals(1,result.beamSource().groups().size());
            assertEquals(10,result.notes().get(1).staffStep());
            double[] durations={.5,.5,last?1:2,last?2:1};
            for (int i=0;i<4;i++) assertEquals(durations[i],ScoreNoteTiming.writtenDurationBeats(result.notes().get(i)),0);
        }
    }

    @Test public void missingPaperOrExtraFlagCannotBecomeAnOpenHalfAndQuarter() {
        var page=divided(338,false,false);
        var prepared=ink.clone();
        fill(330,182,18,12,50);
        var raw=ink;
        ink=prepared;
        assertSame(page,decode(page,raw));
        fill(493,247,5,28,50);
        assertSame(page,decode(page,ink.clone()));
    }

    @Test public void distinctOpenHeadsOnSharedStemAreNotOneLedgerHalf() {
        for (int ry:new int[]{8,9,10}) {
            var page=divided(338,true,false);
            fill(318,171,42,46,240);
            for (int cy:new int[]{186,202}) {
                for (int v=-ry;v<=ry;v++) for (int u=-11;u<=11;u++) {
                    double rr=u*u/121.0+v*v/(double)(ry*ry);
                    if (rr<=1 && rr>.31) fill(338+u,cy+v,1,1,50);
                }
            }
            fill(315,193,46,3,50);
            fill(347,186,3,72,50);
            assertSame(page,decode(page,ink.clone()));
        }
    }
    @Test public void shallowPenOverrunNeedsTwoConnectedRailsAndAnExistingOwner() {
        var page=dotted(List.of(2,0,1,1,1),true);
        fill(418,181,3,30,50);
        var result=decode(page,ink.clone());
        assertEquals(7,result.notes().size());
        assertEquals(1,result.notes().get(5).beamCount());
        byte[] prepared=ink.clone();
        fill(426,268,19,13,240);
        var raw=ink;
        ink=prepared;
        assertSame(page,decode(page,raw));
        fill(418,155,3,30,50);
        assertSame(page,decode(page,ink.clone()));
    }

    private ScorePageInterpretation changing(boolean turn, boolean conflict) {
        ink=new byte[W*H];
        java.util.Arrays.fill(ink,(byte)240);
        var notes=new ArrayList<ScoreNoteEvent>();
        for (int staff=0;staff<2;staff++) {
            int top=50+160*staff;
            for (int j=0;j<5;j++) fill(10,top+16*j,540,1,145);
            for (int j=0;j<9;j++) {
                int x=65+j*55-(staff==1 && j==0?15:0),step=4+staff+(j==6 && staff==1 && conflict?1:0);
                int y=top+(8-step)*8;
                boolean up=staff==0 && j<4,flag=staff==1 && j==0;
                fill(x-6,y-6,13,13,50);
                int rail=up?top-16:top+72;
                fill(x+1,Math.min(y,rail),3,Math.abs(rail-y),45);
                if (flag) {
                    fill(x+34,y-16,3,60,45);
                    if (turn) fill(x+2,y+41,34,5,50);
                } else if (j!=3 && j!=8) {
                    fill(x+1,rail-4,57,8,50);
                    if (j==7) fill(x+1,rail-17,57,7,50);
                }
                if (j==(staff==0?6:2)) continue;
                var n=new ScoreNoteEvent(0,x/(float)W,step,staff,3,y/(float)H,false);
                notes.add(flag?n.withBeamAndStem(0,0,1):n.withBeamAndStem(1,up?1:-1,0));
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes);
    }

    @Test public void opposedGroupsPreserveTheSeparateFlagAndAllClockOwners() {
        var input=changing(true,false);
        var result=ParallelManuscriptLanes.apply(input,ink,ink.clone(),W,H,staves,0);
        assertEquals(18,result.notes().size());
        assertEquals(4,result.beamSource().groups().size());
        assertEquals(1,result.beamSource().detachedColumns().size());
        var clock=new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        ParallelManuscriptLanes.place(result,clock);
        assertEquals(18,clock.size());
        for (int staff=0;staff<2;staff++) {
            int key=staff;
            var part=result.notes().stream().filter(n -> n.staffIndex()==key).toList();
            assertEquals(new GrandStaffPulseClock.Placement(0,.5,4),clock.get(part.get(0)));
            assertEquals(new GrandStaffPulseClock.Placement(3.75,.25,4),clock.get(part.get(8)));
        }
    }

    @Test public void disagreementOrPickupCannotImportTheOtherPartsClock() {
        var input=changing(true,false);
        var pickup=input.withOpeningPickup(true);
        assertSame(pickup,ParallelManuscriptLanes.apply(pickup,ink,ink.clone(),W,H,staves,0));
        var raw=ink.clone();
        changing(false,false);
        assertSame(input,ParallelManuscriptLanes.apply(input,ink,raw,W,H,staves,0));
        var conflict=changing(true,true);
        assertSame(conflict,ParallelManuscriptLanes.apply(conflict,ink,ink.clone(),W,H,staves,0));
    }

    private ScorePageInterpretation broadBeam(boolean mark,boolean second) {
        ink=new byte[W*H];
        java.util.Arrays.fill(ink,(byte)240);
        var notes=new ArrayList<ScoreNoteEvent>();
        for (int j=0;j<5;j++) fill(10,210+16*j,550,1,145);
        int[] positions={65,158,295,373,451};
        for (int j=0;j<positions.length;j++) {
            int x=positions[j];
            fill(x-6,220,13,13,50);
            fill(x+1,226,3,48,45);
            if (j==1 && mark) fill(x+57,222,6,6,45);
            if (j>=2 && j<4) {
                fill(x+1,270,80,8,45);
                if (second) fill(x+1,257,80,7,45);
            }
            if (j<4) notes.add(new ScoreNoteEvent(0,x/(float)W,6,1,3,226f/H,
                    false,0,j<2?0:2,2,j<2?1:0));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes);
    }

    @Test public void broadRailRequiresContinuousInkAndAnIndependentDot() {
        var input=broadBeam(true,false);
        var result=ParallelManuscriptLanes.apply(input,ink,ink.clone(),W,H,staves,0);
        assertEquals(5,result.notes().size());
        assertEquals(1,result.notes().get(1).augmentationDots());
        assertEquals(List.of(1,1),result.beamSource().groups().get(0).bridges());
        var raw=ink.clone();
        broadBeam(false,false);
        assertSame(input,ParallelManuscriptLanes.apply(input,ink,raw,W,H,staves,0));
        broadBeam(true,true);
        assertSame(input,ParallelManuscriptLanes.apply(input,raw,ink,W,H,staves,0));
    }

    private ScorePageInterpretation shadedHalf(boolean stem,boolean lead) {
        ink=new byte[W*H];
        java.util.Arrays.fill(ink,(byte)240);
        var notes=new ArrayList<ScoreNoteEvent>();
        for (int j=0;j<5;j++) fill(10,210+16*j,550,1,145);
        if (lead) {
            fill(58,204,13,13,50);
            notes.add(new ScoreNoteEvent(0,.01f,8,1,3,210f/H,false,0,0,2,1));
        }
        fill(134,244,13,13,50);
        fill(141,200,3,50,50);
        fill(474,204,13,13,50);
        fill(481,210,3,64,50);
        for (int y=-14;y<=14;y++) for (int x=-15;x<=15;x++) {
            int r=4*x*x+5*y*y;
            if (r<860 && r>210) fill(310+x,210+y,1,1,50);
        }
        if (stem) fill(320,210,3,64,50);
        notes.add(new ScoreNoteEvent(0,80/500f,3,1,3,250f/H,false,0,0,2,1).withStemDirection(1));
        notes.add(new ScoreNoteEvent(0,250/500f,7,1,3,215f/H,false,0,0,2,4));
        notes.add(new ScoreNoteEvent(0,420/500f,8,1,3,210f/H,false,0,0,2,1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(60f/W,560f/W,0,1)),notes);
    }

    @Test public void aStaffLineInsideAnOpenHeadNeedsAnAttachedShaft() {
        var input=shadedHalf(true,false);
        var result=ParallelManuscriptLanes.apply(input,ink,ink.clone(),W,H,staves,0);
        assertEquals(8,result.notes().get(1).staffStep());
        assertEquals(2,result.notes().get(1).unbeamedDurationBeats(),0);
        var raw=ink.clone();
        shadedHalf(false,false);
        assertSame(input,ParallelManuscriptLanes.apply(input,ink,raw,W,H,staves,0));
        assertSame(input,ParallelManuscriptLanes.apply(input,raw,ink,W,H,staves,0));
        var extra=shadedHalf(true,true);
        assertSame(extra,ParallelManuscriptLanes.apply(extra,ink,ink.clone(),W,H,staves,0));
    }

    private ScorePageInterpretation openingPair(boolean natural) {
        ink=new byte[W*H];
        java.util.Arrays.fill(ink,(byte)246);
        for (int line=0;line<5;line++) fill(130,50+line*16,440,1,138);
        for (int x:new int[]{200,245,494}) {
            int y=x==245?82:66;
            fill(x-6,y-6,13,13,35);
            fill(x+1,y,3,126-y,35);
        }
        fill(201,117,48,8,40);
        fill(173,37,3,38,30);
        fill(181,58,3,38,30);
        fill(173,58,11,5,30);
        fill(173,70,11,5,30);
        fill(319,49,33,5,40);
        fill(319,62,33,5,40);
        fill(319,49,3,16,40);
        fill(349,49,3,56,40);
        var notes=new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(1,.2f,3,1,3,250f/H,false));
        notes.add(new ScoreNoteEvent(1,(339-130)/440f,8,0,3,50f/H,false).withBeamAndStem(0,0,1).withLeadingRest(.5f));
        notes.add(new ScoreNoteEvent(1,(494-130)/440f,6,0,3,66f/H,false).withBeamAndStem(0,0,1));
        int[] steps={5,3,6,5};
        int[] columns={200,245,335,494};
        for (int i=0;i<4;i++) {
            var n=new ScoreNoteEvent(1,(columns[i]-130)/440f,steps[i],2,3,(370+(8-steps[i])*8)/(float)H,false);
            if (natural && i==0) n=n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
            notes.add(n.withBeamAndStem(i<2?1:0,-1,i<2?0:i==2?2:1));
        }
        notes.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var page=new ScorePageInterpretation(List.of(new MeasureRegion(0,130f/W,.02f,.98f),
                new MeasureRegion(130f/W,570f/W,.02f,.98f)),notes);
        return page.withRests(List.of(new ScoreRestEvent(1,(245-130)/440f,82f/H,23f/H,0,3,.5)))
                .withClockContextSource(page.clockContextSource().withRestCount(1));
    }

    @Test public void openingPairRequiresASignABeamAndAnOpenBody() {
        var unconfirmed=openingPair(false);
        assertSame(unconfirmed,ParallelManuscriptLanes.openings(unconfirmed,ink,ink.clone(),W,H,staves,0));
        var input=openingPair(true);
        var raw=ink.clone();
        var fixed=ParallelManuscriptLanes.openings(input,ink,raw,W,H,staves,0);
        var row=fixed.notes().stream().filter(n -> n.staffIndex()==0).toList();
        assertEquals(List.of(6,4,7,6),row.stream().map(ScoreNoteEvent::staffStep).toList());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_NATURAL,row.get(0).writtenAccidental());
        assertEquals(2,row.get(2).unbeamedDurationBeats(),0);
        assertEquals(0,row.get(2).leadingRestBeats(),0);
        assertEquals(1,fixed.beamSource().groups().size());
        assertTrue(fixed.rests().isEmpty());
        assertSame(fixed,ParallelManuscriptLanes.openings(fixed,ink,raw,W,H,staves,0));
        fill(214,115,20,12,240);
        assertSame(input,ParallelManuscriptLanes.openings(input,ink,raw,W,H,staves,0));
        ink=raw.clone();
        fill(321,51,28,14,35);
        assertSame(input,ParallelManuscriptLanes.openings(input,raw,ink,W,H,staves,0));
        ink=raw.clone();
        fill(168,32,20,70,240);
        assertSame(input,ParallelManuscriptLanes.openings(input,raw,ink,W,H,staves,0));
    }

    private ScorePageInterpretation parallelHold() {
        ink=new byte[W*H];
        java.util.Arrays.fill(ink,(byte)246);
        for (int line=0;line<5;line++) fill(130,50+line*16,440,1,164);
        fill(317,114,80,1,182);
        fill(177,50,35,5,40);
        fill(177,62,35,5,40);
        fill(177,50,3,16,40);
        fill(205,50,7,17,40);
        fill(207,59,3,55,40);
        fill(261,79,10,2,120);
        for (int x:new int[]{350,488}) {
            fill(x-6,60,13,13,35);
            fill(x+1,66,3,47,35);
        }
        fill(407,70,6,6,40);
        fill(521,49,3,63,40);
        fill(489,108,35,5,40);
        var notes=new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(1,.2f,3,1,3,250f/H,false));
        notes.add(new ScoreNoteEvent(1,(350-130)/440f,6,0,3,66f/H,false).withBeamAndStem(0,0,1).withLeadingRest(.5f));
        notes.add(new ScoreNoteEvent(1,(488-130)/440f,6,0,3,66f/H,false).withBeamAndStem(2,0,0));
        int[] columns={197,350,488};
        for (int i=0;i<3;i++) {
            int step=i==0?6:5;
            var n=new ScoreNoteEvent(1,(columns[i]-130)/440f,step,2,3,(370+(8-step)*8)/(float)H,false);
            notes.add(n.withBeamDotsAndStem(i==2?1:0,i==1?1:0,-1,i==0?2:i==1?1:0));
        }
        notes.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var page=new ScorePageInterpretation(List.of(new MeasureRegion(0,130f/W,.02f,.98f),
                new MeasureRegion(130f/W,570f/W,.02f,.98f)),notes);
        return page.withRests(List.of(new ScoreRestEvent(1,(266-130)/440f,82f/H,23f/H,0,3,.5)))
                .withClockContextSource(page.clockContextSource().withRestCount(1));
    }

    @Test public void openHoldNeedsBothRimsOneDotAndOnlyOneReturningFlag() {
        var input=parallelHold();
        var raw=ink.clone();
        var fixed=ParallelManuscriptLanes.openings(input,ink,raw,W,H,staves,0);
        var row=fixed.notes().stream().filter(n -> n.staffIndex()==0).toList();
        assertEquals(List.of(7,6,6),row.stream().map(ScoreNoteEvent::staffStep).toList());
        assertEquals(2,row.get(0).unbeamedDurationBeats(),0);
        assertEquals(1,row.get(1).augmentationDots());
        assertEquals(1,row.get(2).beamCount());
        assertEquals(1,fixed.beamSource().detachedColumns().size());
        assertTrue(fixed.rests().isEmpty());
        assertSame(fixed,ParallelManuscriptLanes.openings(fixed,ink,raw,W,H,staves,0));
        for (int[] conflict:new int[][]{{407,70,6,6,245},{447,70,6,6,40},{180,50,25,17,50},
                {506,80,4,22,40},{259,76,9,9,45},{269,76,2,18,118},{269,76,2,18,151}}) {
            ink=raw.clone();
            fill(conflict[0],conflict[1],conflict[2],conflict[3],conflict[4]);
            assertSame(java.util.Arrays.toString(conflict),input,
                    ParallelManuscriptLanes.openings(input,raw,ink,W,H,staves,0));
        }
    }

    private ScorePageInterpretation pickupControl(boolean alternate) {
        ink=new byte[W*H];
        java.util.Arrays.fill(ink,(byte)246);
        for (int t:new int[]{50,210}) {
            for (int l=0;l<5;l++) fill(130,t+l*16,440,1,166);
            fill(153,t-15,5,5,35);
        }
        int[] xs={202,274,330,390,445,505};
        int[] steps={9,10,10,9,8,9};
        var notes=new ArrayList<ScoreNoteEvent>();
        for (int i=0;i<xs.length;i++) {
            int x=xs[i],step=steps[i],y=50+(8-step)*8;
            fill(x-6,y-6,13,13,35);
            if (step==10) fill(x-15,y-2,32,4,30);
            fill(x,y,3,i==5?65:50,35);
            if (i<5) {
                fill(x+28,y,3,50,35);
                fill(x,y+46,31,4,35);
            }
            if (i!=1 && i!=2) notes.add(new ScoreNoteEvent(1,(x-130)/440f,step,0,3,y/(float)H,false)
                    .withBeamAndStem(0,0,1));
            if (i>=1 && i<=3) notes.add(new ScoreNoteEvent(1,(x-130)/440f,step,1,3,(y+160)/(float)H,false)
                    .withBeamAndStem(alternate?2:1,-1,0));
        }
        fill(248,5,3,38,30);
        fill(256,26,3,38,30);
        fill(248,26,11,5,30);
        fill(248,38,11,5,30);
        notes.add(new ScoreNoteEvent(1,.2f,6,2,3,386f/H,false).withBeamDotsAndStem(0,1,-1,1));
        notes.add(new ScoreNoteEvent(1,.7f,7,2,3,378f/H,false).withBeamAndStem(2,0,0));
        notes.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,130f/W,.02f,.98f),
                new MeasureRegion(130f/W,570f/W,.02f,.98f)),notes);
    }

    @Test public void returningLedgerStemsDetermineThePulseIndependentlyOfThePartner() {
        for (boolean alternate:new boolean[]{false,true}) {
            var input=pickupControl(alternate);
            var fixed=ParallelManuscriptLanes.openings(input,ink,ink.clone(),W,H,staves,0);
            var notes=fixed.notes().stream().filter(n->n.staffIndex()==0).toList();
            assertEquals(6,notes.size());
            assertEquals(.5,notes.get(0).leadingRestBeats(),0);
            assertEquals(ScoreNoteEvent.ACCIDENTAL_NATURAL,notes.get(1).writtenAccidental());
            assertEquals(List.of(1,1,1,1,1,0),notes.stream().map(ScoreNoteEvent::beamCount).toList());
            assertEquals(input.notes().stream().filter(n->n.staffIndex()!=0).toList(),
                    fixed.notes().stream().filter(n->n.staffIndex()!=0).toList());
            for (int[] area:new int[][]{{293,29,6,6},{274,78,56,6},{287,43,3,31},{533,42,3,50}}) {
                var raw=ink.clone();
                for (int y=area[1];y<area[1]+area[3];y++)
                    java.util.Arrays.fill(raw,y*W+area[0],y*W+area[0]+area[2],(byte)35);
                assertSame(input,ParallelManuscriptLanes.openings(input,raw,raw.clone(),W,H,staves,0));
            }
            for (int[] area:new int[][]{{153,35,5,5},{153,195,5,5},{301,30,5,58},{248,4,11,60},{505,79,5,31}}) {
                var raw=ink.clone();
                for (int y=area[1];y<area[1]+area[3];y++)
                    java.util.Arrays.fill(raw,y*W+area[0],y*W+area[0]+area[2],(byte)245);
                assertSame(input,ParallelManuscriptLanes.openings(input,ink,raw,W,H,staves,0));
            }
        }
    }

    @Test public void aNewOpeningMustNotMoveAnUnresolvedNeighbor() {
        var page=parallelHold();
        var notes=new ArrayList<>(page.notes());
        var owners=new ArrayList<Integer>();
        for (int i=0;i<notes.size();i++) {
            owners.add(i);
            if (notes.get(i).staffIndex()==1)
                notes.set(i,new ScoreNoteEvent(1,(200-130)/440f,3,1,3,250f/H,false));
        }
        var input=page.withNotes(notes,owners);
        assertSame(input,ParallelManuscriptLanes.openings(input,ink,ink.clone(),W,H,staves,0));
    }

    private ScorePageInterpretation spareBar(boolean rest) {
        ink=new byte[W*H];
        java.util.Arrays.fill(ink,(byte)244);
        var notes=new ArrayList<ScoreNoteEvent>();
        var origins=new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        var groups=new ArrayList<ScoreBeamSource.Group>();
        notes.add(new ScoreNoteEvent(0,.3f,6,1,3,226f/H,false));
        origins.add(Optional.empty());
        for (int k:new int[]{0,2}) {
            var columns=new ArrayList<ScoreBeamSource.Column>();
            for (int i=0;i<8;i++) {
                var anchor=new ScoreBeamSource.Anchor(0,notes.size());
                origins.add(Optional.of(anchor));
                columns.add(new ScoreBeamSource.Column(List.of(anchor)));
                notes.add(new ScoreNoteEvent(1,.08f+i*.12f,5,k,3,(74+160*k)/(float)H,false).withBeamAndStem(1,-1,0));
            }
            groups.add(new ScoreBeamSource.Group("parallel-rail-0-1-"+k+"-0",columns,List.of(1,1,1,1,1,1,1),List.of()));
        }
        for (int line=0;line<5;line++) fill(130,210+line*16,440,1,166);
        if (rest) {
            fill(208,235,24,8,32);
            notes.add(new ScoreNoteEvent(1,(391-130)/440f,7,1,3,218f/H,false).withBeamAndStem(0,0,1));
            origins.add(Optional.empty());
        }
        for (int x:rest?new int[]{408}:new int[]{220,408}) {
            fill(x-18,208,37,20,35);
            fill(x-15,215,29,6,245);
            fill(x+15,218,3,51,35);
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,130f/W,0,1),
                new MeasureRegion(130f/W,570f/W,0,1)),notes)
                .withBeamSource(new ScoreBeamSource(groups,List.of(),origins));
    }

    @Test public void sparseHalfBarRequiresBothWrittenColumnsAndUnbrokenStems() {
        for (boolean rest:new boolean[]{false,true}) {
            var input=spareBar(rest);
            var fixed=ParallelManuscriptLanes.openings(input,ink,ink.clone(),W,H,staves,0);
            var row=fixed.notes().stream().filter(n->n.staffIndex()==1 && n.measureIndex()==1).toList();
            assertEquals(rest?1:2,row.size());
            assertEquals(rest?2:0,row.get(0).leadingRestBeats(),0);
            assertTrue(row.stream().allMatch(n->n.staffStep()==7 && n.unbeamedDurationBeats()==2 && n.stemDirection()==-1));
            assertEquals(rest?1:0,fixed.rests().size());
            assertEquals(fixed.rests().size(),fixed.clockContextSource().restCount());
            assertEquals(fixed.notes().size(),fixed.clockContextSource().noteCount());
            assertSame(fixed,ParallelManuscriptLanes.openings(fixed,ink,ink.clone(),W,H,staves,0));
            for (int[] area:new int[][]{{423,239,4,33,245},{391,215,33,6,35},{340,225,5,5,30},
                    {197,204,46,67,245},{261,218,3,48,30}}) {
                var raw=ink.clone();
                for (int y=area[1];y<area[1]+area[3];y++)
                    java.util.Arrays.fill(raw,y*W+area[0],y*W+area[0]+area[2],(byte)area[4]);
                assertSame(input,ParallelManuscriptLanes.openings(input,raw,raw.clone(),W,H,staves,0));
            }
        }
    }

    private ScorePageInterpretation mixedHalves(boolean incorrectPeer) {
        ink=new byte[W*H];
        java.util.Arrays.fill(ink,(byte)245);
        var origins=new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        var groups=new ArrayList<ScoreBeamSource.Group>();
        var notes=new ArrayList<ScoreNoteEvent>();
        for (int line=0;line<5;line++) fill(130,210+line*16,440,1,166);
        var columns=new ArrayList<ScoreBeamSource.Column>();
        for (int i=0;i<8;i++) {
            var anchor=new ScoreBeamSource.Anchor(0,i);
            origins.add(Optional.of(anchor));
            columns.add(new ScoreBeamSource.Column(List.of(anchor)));
            notes.add(new ScoreNoteEvent(1,.1f+i*.12f,4,2,3,402f/H,false).withBeamAndStem(1,-1,0));
        }
        for (int i:new int[]{0,4}) groups.add(new ScoreBeamSource.Group("parallel-rail-0-1-2-"+i,
                columns.subList(i,i+4),List.of(1,1,1),List.of()));
        int[] xs={178,246,352,498};
        for (int i=0;i<4;i++) {
            int x=xs[i],step=i==2?7:8;
            float u=(x-130)/440f;
            notes.add(new ScoreNoteEvent(1,u,step+1,0,3,(50+(7-step)*8f)/H,false)
                    .withBeamAndStem(i<2?1:0,-1,i<2?0:i==2&&!incorrectPeer?2:1));
            origins.add(Optional.empty());
            if (i==2) {
                fill(x-18,208,37,20,35);
                fill(x-15,215,29,6,245);
                fill(x+15,218,3,51,35);
                continue;
            }
            fill(x-6,204,13,13,35);
            fill(x,210,3,i==3?65:50,35);
            if (i<2) {
                fill(x+28,210,3,50,35);
                fill(x,256,31,4,35);
            }
            notes.add(new ScoreNoteEvent(1,u,step,1,3,210f/H,false).withBeamAndStem(0,0,1));
            origins.add(Optional.empty());
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,130f/W,0,1),
                new MeasureRegion(130f/W,570f/W,0,1)),notes)
                .withBeamSource(new ScoreBeamSource(groups,List.of(),origins));
    }

    @Test public void aMissingInteriorHalfNeedsTheLocalFlagsAndIndependentPulse() {
        var input=mixedHalves(false);
        var fixed=ParallelManuscriptLanes.openings(input,ink,ink.clone(),W,H,staves,0);
        var row=fixed.notes().stream().filter(n->n.staffIndex()==1).toList();
        assertEquals(List.of(1,1,0,0),row.stream().map(ScoreNoteEvent::beamCount).toList());
        assertEquals(List.of(0f,0f,2f,1f),row.stream().map(ScoreNoteEvent::unbeamedDurationBeats).toList());
        assertEquals(7,row.get(2).staffStep());
        assertSame(fixed,ParallelManuscriptLanes.openings(fixed,ink,ink.clone(),W,H,staves,0));
        for (int[] area:new int[][]{{274,211,3,48,245},{367,236,3,33,245},{337,215,30,6,30},
                {308,215,8,6,30},{523,210,3,50,30}}) {
            var raw=ink.clone();
            for(int y=area[1];y<area[1]+area[3];y++)
                java.util.Arrays.fill(raw,y*W+area[0],y*W+area[0]+area[2],(byte)area[4]);
            assertSame(input,ParallelManuscriptLanes.openings(input,raw,raw.clone(),W,H,staves,0));
        }
        var changed=mixedHalves(true);
        assertSame(changed,ParallelManuscriptLanes.openings(changed,ink,ink.clone(),W,H,staves,0));
    }
}
