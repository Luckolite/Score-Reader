// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SharpChordAliasTest {
    private static final int W = 1200, H = 500;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(100, 180, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(280, 360, 20, 1, 2));

    private static ScoreNoteEvent note(int x, int step, int stem) {
        return new ScoreNoteEvent(0, (float)x/W, step, 1, 2, (360-10f*step)/H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(stem);
    }

    @Test public void requiresBothOpenCentersAndForkedTips() {
        var first = new ScoreNoteEvent(0, .1f, 3, 1, 2, .66f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withStemDirection(-1);
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,.05f,.95f)),
                List.of(first, first.withStaffStep(5), note(500,7,0), note(500,5,0), note(530,6,1)));
        byte[] g = new byte[W*H];
        Arrays.fill(g,(byte)255);
        for (int y=270; y<=330; y++) for (int x : new int[]{495,505})
            Arrays.fill(g,y*W+x-2,y*W+x+3,(byte)0);
        for (int j : new int[]{290,310}) for (int y=j-4; y<=j+4; y++)
            Arrays.fill(g,y*W+491,y*W+510,(byte)0);
        for (int y=240; y<=300; y++) g[y*W+541] = 0;
        assertTrue(SharpChordAlias.fork(g,W,H,500,300,20));
        assertSame(score, SharpChordAlias.apply(score,g,W,H,STAFFS));
        for (int y : new int[]{280,300}) for (int i=-11; i<=11; i++) for (int j=-13; j<=13; j++) {
            double k = j + .65*i;
            double r = k*k/100 + i*i/144.0;
            if (r<=1 && r>=.25) g[(y+j)*W+532+i]=0;
        }
        var incomplete = new ScorePageInterpretation(score.measures(), score.notes().subList(2,5));
        assertSame(incomplete, SharpChordAlias.apply(incomplete,g,W,H,STAFFS));
        var fixed = SharpChordAlias.apply(score,g,W,H,STAFFS);
        assertEquals(4, fixed.notes().size());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, fixed.notes().get(2).writtenAccidental());
        assertEquals(8, fixed.notes().get(3).staffStep());
        Arrays.fill(g,270*W,280*W,(byte)255);
        assertSame(score, SharpChordAlias.apply(score,g,W,H,STAFFS));
    }
}
