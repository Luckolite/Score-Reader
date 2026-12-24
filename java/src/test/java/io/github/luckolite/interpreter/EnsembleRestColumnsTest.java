// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleRestColumnsTest {
    private static final int W = 400, H = 480;
    private final byte[] gray = new byte[W * H];
    private final List<PlayingTechniqueDetector.Staff> staves = new ArrayList<>();
    private final ScoreNoteEvent alias = new ScoreNoteEvent(0,.5f,5,0,4,52f/H,false,0,0,2,1);
    private final ScoreNoteEvent prior = new ScoreNoteEvent(0,.25f,6,0,4,44f/H,false,0,0,2,2).withStemDirection(1);

    public EnsembleRestColumnsTest() {
        Arrays.fill(gray, (byte) 255);
        for (int i = 0; i < 4; i++) {
            int y = 60 + 120*i;
            staves.add(new PlayingTechniqueDetector.Staff(y-32,y+32,16,i,4));
        }
    }

    private void block(int staff, int dir) {
        int y = 60 + 120*staff - (dir > 0 ? 16 : 0);
        Arrays.fill(gray,y*W+160,y*W+240,(byte)0);
        for (int i=1;i<=8;i++) Arrays.fill(gray,(y+i*dir)*W+189,(y+i*dir)*W+212,(byte)0);
    }

    private ScorePageInterpretation run(ScoreNoteEvent... notes) {
        var p = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(notes));
        return EnsembleRestColumns.apply(p,gray,W,H,staves);
    }

    @Test public void onlyAlignedBlocksRestoreHalfRestAndFollowingHint() {
        block(0,-1);
        block(1,-1);
        assertEquals(2,run(prior,alias).notes().size());
        block(2,-1);
        var p=run(prior,alias);
        assertEquals(1,p.notes().size());
        assertEquals(2,p.notes().get(0).followingRestBeats(),0);
        assertEquals(2,p.rests().get(0).durationBeats(),0);
        assertFalse(p.rests().get(0).isFullMeasure());
        assertEquals(1,p.clockContextSource().restCount());
    }

    @Test public void hangingBlockIsFullMeasureOnlyInSilentPart() {
        for (int i=0;i<3;i++) block(i,1);
        assertTrue(run(alias).rests().get(0).isFullMeasure());
        assertTrue(run(prior,alias).rests().isEmpty());
    }

    @Test public void stemmedNoteAndMismatchedBlockDirectionsArePreserved() {
        block(0,1);
        block(1,-1);
        block(2,-1);
        assertEquals(1,run(alias).notes().size());
        block(3,-1);
        assertEquals(1,run(alias.withStemDirection(1)).notes().size());
    }

    @Test public void twoTailsNeededForDynamic() {
        var n = new ScoreNoteEvent(0,.5f,-2,0,4,108f/H,false,0,1,2,0);
        for (int i=100;i<115;i++) Arrays.fill(gray,i*W+180,i*W+228,(byte)0);
        for (int i=115;i<124;i++) Arrays.fill(gray,i*W+180,i*W+189,(byte)0);
        assertEquals(1,run(n).notes().size());
        for (int i=115;i<124;i++) Arrays.fill(gray,i*W+204,i*W+213,(byte)0);
        assertTrue(run(n).notes().isEmpty());
        assertTrue(run(n.withBeamAndStem(2,0,0)).notes().isEmpty());
        assertEquals(1,run(n.withBeamAndStem(2,1,0)).notes().size());
    }

    @Test public void recoveredBlockNeedsIndependentPartSupport() {
        block(0,-1);
        var first = new ScoreRestEvent(0,.5f,.4f,.02f,1,4,2);
        var second = new ScoreRestEvent(0,.5f,.6f,.02f,2,4,2);
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(prior,alias));
        var duplicate = page.withRests(List.of(first, first));
        assertSame(duplicate, EnsembleRestColumns.apply(duplicate,gray,W,H,staves));
        var result = EnsembleRestColumns.apply(page.withRests(List.of(first,second)),gray,W,H,staves);
        assertEquals(1,result.notes().size());
        assertEquals(3,result.rests().size());
    }
}
