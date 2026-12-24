// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleDirectionLettersTest {
    private static final int W=600, H=540;
    private final byte[] gray=new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> staffs=List.of(
            new PlayingTechniqueDetector.Staff(66,130,16,0,3),
            new PlayingTechniqueDetector.Staff(246,310,16,1,3),
            new PlayingTechniqueDetector.Staff(426,490,16,2,3));

    public EnsembleDirectionLettersTest() {
        Arrays.fill(gray,(byte)255);
    }

    @Test public void isolatedPianoNeedsLevelBowlAndSlopingDescender() {
        var n = new ScoreNoteEvent(0,.5f,0,0,2,130f/H,false,0,0,2,1);
        var b = List.of(new MeasureRegion(0,1,0,1));
        var lower = new ScoreNoteEvent(0,.54f,2,1,2,290f/H,false,0,0,2,1);
        var notes = List.of(n, lower);
        var rows = List.of(new PlayingTechniqueDetector.Staff(50,130,20,0,2),
                new PlayingTechniqueDetector.Staff(230,310,20,1,2));
        var p = new ScorePageInterpretation(b, notes, 1, List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(new ScoreDynamicChange(0,.53f,0,2,0,.53f,-8,0,false,false)));
        for (int j = -4; j <= 24; j++) {
            int l = (130+j)*W + 287 - Math.round(j*.36f);
            Arrays.fill(gray,l-3,l+4,(byte)0);
            Arrays.fill(gray,l+13,l+21,(byte)0);
            if (j <= -2 || j >= 22) Arrays.fill(gray,l,l+15,(byte)0);
        }
        assertSame(p,EnsembleDirectionLetters.apply(p,gray,W,H,rows));
        for (int j = 25; j <= 40; j++) {
            int l = (130+j)*W + 287 - Math.round(j*.36f);
            Arrays.fill(gray,l-3,l+4,(byte)0);
        }
        assertEquals(List.of(lower),EnsembleDirectionLetters.apply(p,gray,W,H,rows).notes());
        var silent = new ScorePageInterpretation(b,notes);
        assertSame(silent,EnsembleDirectionLetters.apply(silent,gray,W,H,rows));
    }

    @Test public void twoHooksNeedAnIndependentBeamedUpstem() {
        var l = new ScoreNoteEvent(0,.2f,-3,0,3,154f/H,false,0,0,2,1).withStemDirection(-1);
        var r = new ScoreNoteEvent(0,.235f,-3,0,3,154f/H,false,0,1,2,0);
        var n = new ScoreNoteEvent(0,.235f,1,0,3,122f/H,false,0,2,2,0).withStemDirection(1);
        assertEquals(3,run(l,r,n).notes().size());
        mark(142);
        assertEquals(2,run(l,r).notes().size());
        assertEquals(3,run(l,r.withStemDirection(-1),n).notes().size());
        assertEquals(3,run(l.withFollowingRest(.5f),r,n).notes().size());
        assertEquals(List.of(n),run(l,r,n).notes());
    }

    private void mark(int y) {
        for (int v=0; v<45; v++) {
            int start=(y+v)*W+123-v/2;
            Arrays.fill(gray,start,start+10,(byte)0);
            Arrays.fill(gray,start+21,start+31,(byte)0);
            if (v<7) Arrays.fill(gray,start,start+31,(byte)0);
        }
    }

    private void letters(int y) {
        for (int v=y-13;v<=y+7;v++) {
            for (int u:new int[]{90,114,138})
                Arrays.fill(gray,v*W+u,v*W+u+20,(byte)0);
        }
    }

    private ScorePageInterpretation run(ScoreNoteEvent... notes) {
        var p=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(notes));
        return EnsembleDirectionLetters.apply(p,gray,W,H,staffs);
    }

    @Test public void borrowedDoubleBeamNeedsAnIndependentUpperOwner() {
        var lower = new ScoreNoteEvent(0,.2f,-3,0,3,154f/H,false,0,2,2,0);
        var upper = new ScoreNoteEvent(0,.2f,1,0,3,122f/H,false,0,2,2,0).withStemDirection(1);
        assertEquals(2,run(lower,upper).notes().size());
        mark(142);
        assertEquals(1,run(lower).notes().size());
        assertEquals(List.of(upper),run(lower,upper).notes());
        assertEquals(2,run(lower.withStemDirection(-1),upper).notes().size());
    }

    @Test public void differentBeamCountRequiresADetachedSign() {
        var lower = new ScoreNoteEvent(0,.2f,-3,0,3,154f/H,false,0,2,2,0);
        var upper = new ScoreNoteEvent(0,.2f,1,0,3,122f/H,false,0,1,2,0).withStemDirection(1);
        mark(142);
        assertEquals(List.of(upper),run(lower,upper).notes());
        for (int y=138;y<145;y++) gray[y*W+126]=0;
        assertEquals(List.of(lower,upper),run(lower,upper).notes());
    }

    @Test public void slantedPairMustRecurOnIndependentStaves() {
        var a=new ScoreNoteEvent(0,.2f,-3,0,3,154f/H,false,0,0,2,1);
        var b=new ScoreNoteEvent(0,.2f,-3,1,3,334f/H,false,0,0,2,1);
        mark(142);
        assertEquals(2,run(a,b).notes().size());
        mark(322);
        assertTrue(run(a,b).notes().isEmpty());
        assertEquals(2,run(a,b.withStemDirection(1)).notes().size());
    }

    @Test public void requireParallelWordsAndUnownedStemlessLetter() {
        var a=new ScoreNoteEvent(0,.25f,10,0,3,48f/H,false,0,0,2,1);
        letters(48);
        letters(228);
        assertEquals(1,run(a).notes().size());
        letters(408);
        assertTrue(run(a).notes().isEmpty());
        assertEquals(1,run(a.withBoundaryTies(1)).notes().size());
    }
}
