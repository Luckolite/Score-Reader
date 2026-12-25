// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class SharedDottedDuplesTest {
    private final byte[] gray = new byte[840*200];
    private final List<PlayingTechniqueDetector.Staff> staff = List.of(
            new PlayingTechniqueDetector.Staff(60, 140, 20, 0, 1));

    private ScorePageInterpretation example(boolean opposed, int marked) {
        Arrays.fill(gray,(byte)255);
        var bars=new ArrayList<MeasureRegion>();
        var notes=new ArrayList<ScoreNoteEvent>();
        for (int m=0;m<3;m++) {
            bars.add(new MeasureRegion(m/3f,(m+1)/3f,.15f,.9f));
            for (int c=0;c<2;c++) for (int j=0;j<2;j++) {
                int x=56+140*c, y=80+40*j;
                int beam=j==0?c:3;
                notes.add(new ScoreNoteEvent(m,x/280f,6-j*4,0,1,y/200f,false,1-c,beam,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY,beam==0?1:0).withStemDirection(j==0?1:opposed?-1:0));
                if (m<marked && c==0) for (int v=y-9;v<=y-5;v++)
                    Arrays.fill(gray,v*840+280*m+x+15,v*840+280*m+x+20,(byte)0);
            }
        }
        return new ScorePageInterpretation(bars,notes);
    }

    @Test public void sharedDottedChordsCountTheirStemOnce() {
        var page=example(false,3);
        var result=SharedDottedDuples.apply(page,gray,840,200,staff);
        assertEquals(List.of(new ScoreMeterChange(0,2,4)),result.meterChanges());
        assertEquals(1,result.notes().get(1).augmentationDots());
        assertEquals(0,result.notes().get(1).beamCount());
        assertEquals(1,result.notes().get(3).beamCount());
    }

    @Test public void independentStemsAndSingleDotWitnessCannotEstablishMeter() {
        var opposed=example(true,3);
        assertSame(opposed,SharedDottedDuples.apply(opposed,gray,840,200,staff));
        var single=example(false,1);
        assertSame(single,SharedDottedDuples.apply(single,gray,840,200,staff));
    }
}
