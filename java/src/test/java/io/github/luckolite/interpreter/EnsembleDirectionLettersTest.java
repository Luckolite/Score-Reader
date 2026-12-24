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
