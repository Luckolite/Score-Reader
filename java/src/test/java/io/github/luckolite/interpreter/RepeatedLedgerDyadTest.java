// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedLedgerDyadTest {
    private static final int W=400, H=400;
    private final byte[] gray=new byte[W*H], labels=new byte[W*H];

    public RepeatedLedgerDyadTest() {
        Arrays.fill(gray,(byte)255);
        head(200,184);
        head(300,184);
        head(300,200);
    }

    private void head(int x,int y) {
        for (int v=y-7;v<=y+7;v++) {
            Arrays.fill(gray,v*W+x-8,v*W+x+9,(byte)0);
            Arrays.fill(labels,v*W+x-8,v*W+x+9,OmrMeasurePostProcessor.NOTEHEAD);
        }
    }

    private ScoreNoteEvent note(int x,int step,int beams) {
        return new ScoreNoteEvent(0,x/(float)W,step,0,2,(176-step*8)/(float)H,false,0,beams,2,beams==0?1:0)
                .withStemDirection(1);
    }

    private ScorePageInterpretation run(int peer,int neighbor) {
        var source=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(
                note(100,peer,1),note(100,-3,1).withWrittenAccidental(-1),
                note(200,neighbor,0),note(200,-6,0),note(300,-6,1)));
        return RepeatedLedgerDyad.apply(source,labels,gray,W,H,List.of(
                new PlayingTechniqueDetector.Staff(112,176,16,0,2),
                new PlayingTechniqueDetector.Staff(272,336,16,1,2)));
    }

    @Test public void recoverOnlyPriorDyadAtEachSupportedPosition() {
        var page=run(-1,1);
        assertEquals(8,page.notes().size());
        assertEquals(-1,page.notes().get(4).staffStep());
        assertEquals(-1,page.notes().get(6).staffStep());
        assertEquals(-3,page.notes().get(7).staffStep());
        assertEquals(-1,page.notes().get(7).writtenAccidental());
        assertEquals(8,page.clockContextSource().noteCount());
    }

    @Test public void requireEarlierDyadAndNeighboringAttack() {
        assertEquals(5,run(0,1).notes().size());
        assertEquals(5,run(-1,2).notes().size());
    }

    @Test public void rejectUnmarkedSpaceOrNewAccidental() {
        for (int y=184;y<204;y++)
            Arrays.fill(labels,y*W+272,y*W+282,OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertEquals(5,run(-1,1).notes().size());
        Arrays.fill(labels,OmrMeasurePostProcessor.NOTEHEAD);
        Arrays.fill(gray,(byte)255);
        assertEquals(5,run(-1,1).notes().size());
    }
}
