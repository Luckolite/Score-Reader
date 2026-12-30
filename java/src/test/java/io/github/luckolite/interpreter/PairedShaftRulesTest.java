// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class PairedShaftRulesTest {
    private static final int W=300, H=280;
    private final byte[] paper=new byte[W*H], labels=new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> staffs=List.of(
            new PlayingTechniqueDetector.Staff(50,114,16,0,2),
            new PlayingTechniqueDetector.Staff(180,244,16,1,2));

    private void ink(int x,int y,int width,int height,int role) {
        for (int j=y;j<y+height;j++) {
            Arrays.fill(paper,j*W+x,j*W+x+width,(byte)0);
            Arrays.fill(labels,j*W+x,j*W+x+width,(byte)role);
        }
    }

    private ScorePageInterpretation setup() {
        Arrays.fill(paper,(byte)255);
        for (int i=0;i<5;i++) ink(10,48+16*i,280,5,OmrMeasurePostProcessor.STAFF);
        ink(100,59,21,15,2);
        ink(100,66,3,95,1);
        ink(100,155,87,6,5);
        var n=new ScoreNoteEvent(0,110f/W,6,0,2,66f/H,false,0,1,2,0)
                .withStemDirection(-1).withArticulations(NoteOrnament.withTremolo(8,2));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(n));
    }

    private ScorePageInterpretation read(ScorePageInterpretation score,byte[] raw) {
        return PrintedRuleInkOwnership.singleStrokes(score,staffs,labels,paper,raw,W,H);
    }

    private void slash(int center, float slope) {
        for (int x=89;x<=113;x++) ink(x,center-3+Math.round((x-101)*slope),1,7,5);
    }

    @Test public void horizontalRulesDoNotChangeWrittenDurationOrOtherMarks() {
        var page=setup();
        var repaired=read(page,paper.clone());
        var n=repaired.notes().get(0);
        assertEquals(8,n.articulations());
        assertEquals(1,n.beamCount());
        assertEquals(.5,ScoreNoteTiming.writtenDurationBeats(n),0);
        assertSame(repaired,read(repaired,paper));
    }

    @Test public void independentSlashesSurviveInsideAndOutsideTheStaff() {
        for (int y:new int[]{98,106,137}) for (float slope:new float[]{-.25f,.25f,-.42f,.42f}) {
            var page=setup();
            slash(y,slope);
            assertSame("y="+y+" slope="+slope,page,read(page,paper));
        }
    }

    @Test public void originalSlashSurvivesNormalization() {
        var page=setup();
        byte[] prepared=paper.clone();
        slash(98,-.27f);
        assertSame(page,PrintedRuleInkOwnership.singleStrokes(page,staffs,labels,prepared,paper,W,H));
    }

    @Test public void centeredHorizontalCutBelowTheStaffDoesNotBecomeALedger() {
        var page=setup();
        ink(85,128,33,6,5);
        assertSame(page,read(page,paper));
    }

    @Test public void unpitchedStrokesAreUnchanged() {
        var page=setup();
        var note=page.notes().get(0).withKind(ScoreNoteEvent.Kind.UNPITCHED);
        page=new ScorePageInterpretation(page.measures(),List.of(note));
        assertSame(page,read(page,paper));
    }

    @Test public void reducedSixteenthAlreadyAccountsForTwoBeams() {
        var page=setup();
        var note=page.notes().get(0).withBeamCount(2);
        page=new ScorePageInterpretation(page.measures(),List.of(note));
        var result=read(page,paper);
        assertEquals(2,result.notes().get(0).beamCount());
        assertEquals(0,NoteOrnament.tremoloBeams(result.notes().get(0).articulations()));
    }

    @Test public void aLongTerminalCurveMustContinueOnBothSides() {
        Arrays.fill(paper, (byte)255);
        for (int x=138;x<=162;x++) ink(x,115-Math.round((x-150)*.3f),1,4,5);
        assertFalse(PrintedRuleInkOwnership.spanningBand(paper,W,150,116,16));
        for (int x=122;x<=162;x++) ink(x,115-Math.round((x-150)*.3f),1,4,5);
        assertFalse(PrintedRuleInkOwnership.spanningBand(paper,W,150,116,16));
        for (int x=163;x<=178;x++) ink(x,115-Math.round((x-150)*.3f),1,4,5);
        assertTrue(PrintedRuleInkOwnership.spanningBand(paper,W,150,116,16));
    }
    private static ScoreNoteEvent pitch(int step, int y) {
        return new ScoreNoteEvent(0, .3f, step, 1, 2, y/200f, false, 0, 0, 2, 1);
    }

    @Test public void aParallelOctaveNeedsARepeatedHeightAndBothMovingHeads() {
        var upper=pitch(2,80);
        var lower=pitch(-5,122);
        var next=pitch(2,92);
        var bass=pitch(-7,134);
        assertTrue(OmrScoreInterpreter.parallelOctaveStep(upper,lower,next,bass,pitch(0,92),200,12));
        assertFalse(OmrScoreInterpreter.parallelOctaveStep(upper,lower,next,bass,pitch(0,99),200,12));
        assertFalse(OmrScoreInterpreter.parallelOctaveStep(upper,lower,upper,bass,pitch(0,80),200,12));
    }
}
