// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class RepeatedDottedCadenceTest {
    private final byte[] gray = new byte[800*160];
    private final List<PlayingTechniqueDetector.Staff> staff = List.of(
            new PlayingTechniqueDetector.Staff(48,112,16,0,1));

    private void box(int x,int y,int w,int h) {
        for (int v=y;v<y+h;v++) Arrays.fill(gray,800*v+x,800*v+x+w,(byte)0);
    }

    private ScorePageInterpretation example(boolean rest,boolean slash) {
        Arrays.fill(gray,(byte)255);
        var notes=new ArrayList<ScoreNoteEvent>();
        for (int m=0;m<2;m++) {
            if (m==1) for (float x:new float[]{.08f,.31f})
                notes.add(new ScoreNoteEvent(m,x,4,0,1,.5f,false,0,0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1).withStemDirection(-1));
            notes.add(new ScoreNoteEvent(m,.55f,4,0,1,.5f,false,m,1-m,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY,m).withStemDirection(-1));
            notes.add(new ScoreNoteEvent(m,.85f,4,0,1,.5f,false,0,1-m,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY,m).withStemDirection(-1));
            if (m==0 || slash) for (int i=0;i<20;i++)
                box(400*m+332+i,124-Math.round(1.22f*i),1,9);
        }
        if (rest) box(86,72,30,9);
        box(237,76,8,8);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,.5f,.08f,.92f),
                new MeasureRegion(.5f,1,.08f,.92f)),notes);
    }

    @Test public void restsAndSlashesCloseTheLastPair() {
        var result=RepeatedDottedCadence.apply(example(true,true),gray,800,160,staff);
        assertEquals(1,result.notes().get(0).augmentationDots());
        assertEquals(1,result.notes().get(5).beamCount());
        assertEquals(2,result.rests().get(0).durationBeats(),0);
    }

    @Test public void missingInkDoesNotForceTheClosingPair() {
        var noRest=example(false,true);
        assertSame(noRest,RepeatedDottedCadence.apply(noRest,gray,800,160,staff));
        var noSlash=example(true,false);
        assertSame(noSlash,RepeatedDottedCadence.apply(noSlash,gray,800,160,staff));
    }
}
