// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class WideHalfHeadsTest {
    private final byte[] gray = new byte[800*200];
    private final List<PlayingTechniqueDetector.Staff> staff = List.of(
            new PlayingTechniqueDetector.Staff(56,120,16,0,1));

    private void box(int x,int y,int w,int h) {
        for (int v=y;v<y+h;v++) Arrays.fill(gray,v*800+x,v*800+x+w,(byte)0);
    }

    private ScorePageInterpretation example(boolean shaft) {
        Arrays.fill(gray,(byte)255);
        var notes=new ArrayList<ScoreNoteEvent>();
        var bars=new ArrayList<MeasureRegion>();
        for (int m=0;m<2;m++) {
            bars.add(new MeasureRegion(m*.5f,(m+1)*.5f,.1f,.9f));
            for (int j=0;j<2;j++) {
                int x=m*400+96+j*160;
                int y=64+j*24;
                box(x-12,y-10,24,5);
                box(x-12,y+6,24,5);
                box(x-15,y-7,4,15);
                box(x+11,y-7,4,15);
                if (j==0 || shaft) box(x-15,y,2,42);
                notes.add(new ScoreNoteEvent(m,(x%400)/400f,7-j*4,0,1,y/200f,false,0,0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY,j==0?2:4).withStemDirection(j==0?-1:0));
            }
        }
        return new ScorePageInterpretation(bars,notes);
    }

    @Test public void shaftAndPairedRimsRecoverTheOtherHalf() {
        var page=example(true);
        var corrected=WideHalfHeads.apply(page,gray,800,200,staff);
        assertEquals(2,corrected.notes().get(1).unbeamedDurationBeats(),0);
        assertEquals(4,corrected.notes().get(1).staffStep());
    }

    @Test public void genuineStemlessWholeIsPreserved() {
        var page=example(false);
        assertSame(page,WideHalfHeads.apply(page,gray,800,200,staff));
    }
}
