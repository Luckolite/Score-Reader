// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class UnsupportedStaffMarksTest {
    private static final int W=400,H=480;
    private final byte[] gray=new byte[W*H], labels=new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> staff=List.of(
            new PlayingTechniqueDetector.Staff(48,112,16,0,3),
            new PlayingTechniqueDetector.Staff(208,272,16,1,3),
            new PlayingTechniqueDetector.Staff(368,432,16,2,3));

    public UnsupportedStaffMarksTest() {
        Arrays.fill(gray,(byte)255);
    }

    private ScorePageInterpretation run(ScoreNoteEvent... notes) {
        var p=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(notes));
        return UnsupportedStaffMarks.apply(p,labels,gray,W,H,staff);
    }

    @Test public void centeredBlockRestoresSilentBar() {
        var mark=new ScoreNoteEvent(0,.5f,5,0,3,70f/H,false,0,0,2,1);
        Arrays.fill(gray,64*W,65*W,(byte)0);
        for(int v=65;v<=72;v++) Arrays.fill(gray,v*W+189,v*W+212,(byte)0);
        var p=run(mark);
        assertTrue(p.notes().isEmpty());
        assertTrue(p.rests().get(0).isFullMeasure());
        assertEquals(1,p.clockContextSource().restCount());
        assertEquals(2,run(mark,mark.withPositionInMeasure(.75f)).notes().size());
    }

    @Test public void openingBetweenFlagAndStemIsNotASecondHead() {
        var n=new ScoreNoteEvent(0,.5f,3,1,3,248f/H,false,0,1,2,0)
                .withStemDirection(-1).withFollowingRest(.5f);
        var p=new ScoreNoteEvent(0,.5f,5,1,3,232f/H,false,0,1,2,0)
                .withStemDirection(-1).withFollowingRest(.5f);
        for(int v=238;v<=258;v++) gray[v*W+192]=gray[v*W+208]=0;
        assertEquals(List.of(p),run(n,p).notes());
        labels[248*W+200]=OmrMeasurePostProcessor.NOTEHEAD;
        assertEquals(2,run(n,p).notes().size());
    }

    @Test public void isolatedStemlessHeadWithoutBlockIsPreserved() {
        var n=new ScoreNoteEvent(0,.5f,5,0,3,70f/H,false,0,0,2,1);
        assertEquals(List.of(n),run(n).notes());
    }

    // A detached arch and its lower loop are one piece of off-staff script.
    private void drawArch(boolean closeLoop) {
        for (int y = 278; y <= 313; y++) {
            for (int x = 184; x <= 230; x++) {
                double arch = Math.hypot((x-204)/19., (y-291)/12.);
                double loop = Math.hypot((x-220)/6., (y-302)/9.);
                if (arch <= 1.12 && arch >= .79 && (y < 291 || x > 218)
                        || closeLoop && loop <= 1.25 && loop >= .64) gray[y*W+x] = 0;
            }
        }
    }

    @Test public void openArchWithDescendingLoopIsNotAWholeNote() {
        drawArch(true);
        var mark = new ScoreNoteEvent(0,.5f,-2,1,3,288f/H,false,0,0,2,4);
        assertTrue(run(mark).notes().isEmpty());
        assertEquals(1, run(mark.withStemDirection(1)).notes().size());
        assertEquals(1, run(mark.withFollowingRest(.5f)).notes().size());
        Arrays.fill(gray,288*W+181,288*W+220,(byte)0);
        assertEquals(1, run(mark).notes().size());
    }

    @Test public void beamCountCannotTurnADetachedCurlIntoANote() {
        for (int beams : new int[]{1, 2}) {
            var mark = new ScoreNoteEvent(0,.5f,-2,1,3,288f/H,false,0,beams,2);
            Arrays.fill(gray, (byte)255);
            drawArch(false);
            assertEquals(List.of(mark), run(mark).notes());
            drawArch(true);
            assertTrue(run(mark).notes().isEmpty());
            assertEquals(1, run(mark.withStemDirection(-1)).notes().size());
            for (int y = 244; y <= 286; y++) gray[y*W+204] = 0;
            assertEquals(List.of(mark), run(mark).notes());
            Arrays.fill(gray, (byte)255);
            drawArch(true);
            Arrays.fill(gray, 288*W+180, 288*W+221, (byte)0);
            assertEquals(List.of(mark), run(mark).notes());
        }
    }

    @Test public void requireClosedLoopAndRejectAClosedHeadOrLongShaft() {
        var mark = new ScoreNoteEvent(0,.5f,-2,1,3,288f/H,false,0,0,2,4);
        drawArch(false);
        assertEquals(1, run(mark).notes().size());
        drawArch(true);
        for (int y = 285; y <= 299; y++) {
            for (int x = 192; x <= 208; x++) {
                double d = Math.hypot(x - 200, y - 292);
                if (d >= 5 && d <= 7) gray[y*W+x] = 0;
            }
        }
        assertEquals(1, run(mark).notes().size());
        Arrays.fill(gray,(byte)255);
        drawArch(true);
        for (int y = 246; y <= 290; y++) gray[y*W+187] = 0;
        assertEquals(1, run(mark).notes().size());
    }

    private void block(byte[] plane,int x,int y,int width,int height,int shade) {
        for (int v=y;v<y+height;v++) Arrays.fill(plane,v*W+x,v*W+x+width,(byte)shade);
    }

    private ScoreNoteEvent noteAt(int x,int y,int step,int beats) {
        return new ScoreNoteEvent(0,x/(float)W,step,1,3,y/(float)H,false,0,0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,beats);
    }

    private List<ScoreNoteEvent> masks(byte[] raw,ScoreNoteEvent... notes) {
        var page=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(notes));
        return UnsupportedStaffMarks.neighboringMasks(page,labels,gray,raw,W,H,staff).notes();
    }

    @Test public void oneOpenBodyCanOwnAnExtraMaskOnItsShaft() {
        var a=noteAt(180,232,5,4);
        var b=noteAt(196,232,5,1).withStemDirection(-1);
        block(gray,164,220,38,24,55);
        block(gray,170,227,21,11,230);
        block(gray,195,232,3,42,65);
        block(labels,173,225,14,14,OmrMeasurePostProcessor.NOTEHEAD);
        block(labels,195,230,4,5,OmrMeasurePostProcessor.NOTEHEAD);
        var raw=gray.clone();
        var merged=masks(raw,a,b);
        assertEquals(1,merged.size());
        assertEquals(2,merged.get(0).unbeamedDurationBeats(),0);
        assertEquals(-1,merged.get(0).stemDirection());
        assertEquals(2,masks(gray,a,b).size());
        assertEquals(2,masks(raw,a,b.withFollowingRest(.5f)).size());
        block(raw,189,220,1,24,235);
        assertEquals(2,masks(raw,a,b).size());
        raw=gray.clone();
        block(raw,196,197,3,28,60);
        assertEquals(2,masks(raw,a,b).size());
    }

    @Test public void ledgerEdgeNeedsBarePaperUnderTheMask() {
        var a=noteAt(180,192,10,1);
        var b=noteAt(196,180,11,1);
        block(gray,173,188,44,8,70);
        block(gray,189,173,14,14,50);
        block(labels,176,188,8,8,OmrMeasurePostProcessor.NOTEHEAD);
        block(labels,189,173,14,14,OmrMeasurePostProcessor.NOTEHEAD);
        assertEquals(List.of(b),masks(gray.clone(),a,b));
        assertEquals(2,masks(gray.clone(),a.withStemDirection(1),b).size());
        block(gray,174,186,13,13,50);
        assertEquals(2,masks(gray.clone(),a,b).size());
    }

    @Test public void darkeningOnePlaneCannotCreateAnExtraChordMember() {
        var a=noteAt(180,248,3,1);
        var b=noteAt(197,240,4,1);
        block(gray,174,244,42,8,55);
        block(gray,190,233,14,14,55);
        block(labels,176,244,8,8,OmrMeasurePostProcessor.NOTEHEAD);
        block(labels,190,233,14,14,OmrMeasurePostProcessor.NOTEHEAD);
        var raw=gray.clone();
        block(raw,174,244,16,8,118);
        assertEquals(List.of(b),masks(raw,a,b));
        assertEquals(2,masks(gray.clone(),a,b).size());
        block(raw,180,248,2,35,80);
        assertEquals(2,masks(raw,a,b).size());
    }

    private void topLineBody(int y) {
        for (int line:new int[]{208,224}) {
            block(labels,125,line,110,1,OmrMeasurePostProcessor.STAFF);
            block(gray,125,line,110,1,140);
        }
        block(gray,173,y-5,15,11,45);
        block(labels,176,y-7,8,8,OmrMeasurePostProcessor.NOTEHEAD);
    }

    private ScoreNoteEvent centered(byte[] raw,ScoreNoteEvent n) {
        var page=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(n));
        return UnsupportedStaffMarks.centeredSteps(page,labels,gray,raw,W,H,staff).notes().get(0);
    }

    @Test public void topLineAndAdjacentSpaceNeedTwoIndependentRuleFlanks() {
        topLineBody(207);
        var n=noteAt(180,203,9,1).withBeamAndStem(1,-1,0);
        assertEquals(n.withStaffStep(8),centered(gray.clone(),n));
        assertEquals(n,centered(gray,n));
        var chord=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(n,n.withStaffStep(8)));
        assertSame(chord,UnsupportedStaffMarks.centeredSteps(chord,labels,gray,gray.clone(),W,H,staff));
        var up=n.withStemDirection(1);
        assertEquals(up,centered(gray.clone(),up));
        var raw=gray.clone();
        block(raw,186,224,40,1,240);
        assertEquals(n,centered(raw,n));
        block(labels,145,208,25,1,0);
        assertEquals(n,centered(gray.clone(),n));
    }

    @Test public void displacedMaskNeedsUnambiguousBodyInBothViews() {
        topLineBody(216);
        var n=noteAt(180,212,8,1).withBeamAndStem(2,-1,0);
        assertEquals(n.withStaffStep(7),centered(gray.clone(),n));
        var raw=gray.clone();
        block(raw,173,211,15,11,255);
        block(raw,173,207,15,11,50);
        assertEquals(n,centered(raw,n));
        block(gray,173,211,15,11,255);
        topLineBody(213);
        assertEquals(n,centered(gray.clone(),n));
    }

    private List<ScoreNoteEvent> corrected(byte[] raw,ScoreNoteEvent... notes) {
        var score=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(notes));
        return UnsupportedStaffMarks.centeredSteps(score,labels,gray,raw,W,H,staff).notes();
    }

    private void ledgerBody(int x,int y) {
        block(gray,x-6,y-5,13,11,45);
        block(labels,x-4,y-4,9,9,OmrMeasurePostProcessor.NOTEHEAD);
    }

    @Test public void offStaffPitchNeedsSeparateSpaceAndLedgerEvidence() {
        var space=noteAt(70,198,9,1);
        var ledger=noteAt(145,191,10,1);
        var disputed=noteAt(220,196,10,1).withBeamAndStem(1,-1,0);
        ledgerBody(70,198);
        ledgerBody(145,191);
        ledgerBody(220,196);
        assertEquals(List.of(space,ledger,disputed),corrected(gray.clone(),space,ledger,disputed));
        block(gray,124,190,43,3,90);
        assertEquals(List.of(ledger,disputed),corrected(gray.clone(),ledger,disputed));
        var restored=disputed.withStaffStep(9);
        assertEquals(List.of(restored,ledger,space),corrected(gray.clone(),disputed,ledger,space));
        var raw=gray.clone();
        block(raw,200,195,10,2,110);
        assertEquals(List.of(space,ledger,disputed),corrected(raw,space,ledger,disputed));
        var tied=disputed.withBoundaryTies(1);
        assertEquals(List.of(space,ledger,tied),corrected(gray.clone(),space,ledger,tied));
        var chord=disputed.withStaffStep(8);
        assertEquals(List.of(space,ledger,disputed,chord),corrected(gray.clone(),space,ledger,disputed,chord));
        block(gray,199,195,43,3,100);
        assertEquals(List.of(space,ledger,disputed),corrected(gray.clone(),space,ledger,disputed));
    }

    @Test public void missedMaskNeedsTwoBodiesCrossingTheTopRule() {
        var anchor=noteAt(150,206,8,1).withBeamAndStem(1,-1,0);
        var n=noteAt(210,204,9,1).withBeamAndStem(1,-1,0);
        for (int line:new int[]{208,224}) {
            block(labels,115,line,135,1,OmrMeasurePostProcessor.STAFF);
            block(gray,115,line,135,1,145);
        }
        ledgerBody(150,206);
        block(gray,204,199,13,12,45);
        assertEquals(List.of(n),corrected(gray.clone(),n));
        assertEquals(List.of(n.withStaffStep(8),anchor),corrected(gray.clone(),n,anchor));
        var raw=gray.clone();
        block(raw,204,209,13,2,255);
        assertEquals(List.of(anchor,n),corrected(raw,anchor,n));
        block(labels,225,224,22,1,0);
        assertEquals(List.of(anchor,n),corrected(gray.clone(),anchor,n));
    }
}
