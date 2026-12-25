// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class RepeatedTupletPulseTest {
    private final byte[] gray = new byte[1200*240];
    private final List<PlayingTechniqueDetector.Staff> staff = List.of(
            new PlayingTechniqueDetector.Staff(70,150,20,0,1));

    private void mark(int x, int y, int w, int h) {
        for (int v=y;v<y+h;v++) Arrays.fill(gray,v*1200+x,v*1200+x+w,(byte)0);
    }

    private ScorePageInterpretation fixture(boolean all) {
        Arrays.fill(gray,(byte)255);
        var notes=new ArrayList<ScoreNoteEvent>();
        var bars=new ArrayList<MeasureRegion>();
        for (int m=0;m<2;m++) {
            bars.add(new MeasureRegion(m*.5f,(m+1)*.5f,.1f,.95f));
            for (int j=0;j<4;j++) {
                int x=60+130*j;
                for (int i=-1;i<=1;i++)
                    notes.add(new ScoreNoteEvent(m,(x+22*i)/600f,4-i,0,1,(110+10*i)/240f,
                            false,0,2,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0).withStemDirection(-1));
                if (m==1 && !all) continue;
                x+=600*m;
                mark(x-6,60,11,3);
                mark(x+3,62,4,6);
                mark(x-2,68,7,3);
                mark(x+3,71,4,6);
                mark(x-6,77,11,3);
            }
            notes.add(new ScoreNoteEvent(m,520/600f,4,0,1,110/240f,false,0,0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1).withStemDirection(-1));
            notes.add(new ScoreNoteEvent(m,560/600f,5,0,1,100/240f,false,0,0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1).withStemDirection(-1));
        }
        return new ScorePageInterpretation(bars,notes);
    }

    @Test public void repeatedInkAndFullDurationsAgree() {
        var page=fixture(true);
        var result=RepeatedTupletPulse.apply(page,gray,1200,240,staff);
        assertEquals(24,result.notes().stream().filter(n->n.tupletDivisor()==3).count());
        assertEquals(1,result.notes().get(12).tupletDivisor());
    }

    @Test public void aSinglePrintedBarCannotRewriteTheOther() {
        var page=fixture(false);
        assertSame(page,RepeatedTupletPulse.apply(page,gray,1200,240,staff));
    }
}
