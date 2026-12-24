// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class AlignedQuarterTest {
    private ScorePageInterpretation phrase(int shift, float shortRest) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int staff = 0; staff < 3; staff++) {
            float lead = staff == 1 ? shortRest : 1;
            rests.add(new ScoreRestEvent(0,.08f,.2f+.25f*staff,.08f,staff,3,lead));
            for (int j = 0; j < 3; j++) {
                int step = 2+j+(staff==2 ? j : 0)+(j==1 && staff!=0 ? shift : 0);
                notes.add(new ScoreNoteEvent(0,.25f+.28f*j,step,staff,3,.2f+.25f*staff,false,0,0,2,
                        j==1 && staff==0 ? 2 : 1).withLeadingRest(j==0 ? lead : 0).withStemDirection(1));
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,.01f,.99f)),notes).withRests(rests);
    }

    @Test public void recoverAlignedStepAndOpeningRest() {
        var input = phrase(0,.25f);
        var result = ParallelClosingFigures.apply(input,new ScoreMeterChange(0,2,2));
        assertEquals(1,result.notes().get(1).unbeamedDurationBeats(),0);
        assertEquals(1,result.rests().get(1).durationBeats(),0);
        assertEquals(1,result.notes().get(3).leadingRestBeats(),0);
    }

    @Test public void keepAlternativeVoiceAndMeter() {
        var other = phrase(1,1);
        assertSame(other, ParallelClosingFigures.apply(other,null));
        var longer = phrase(0,1);
        assertSame(longer, ParallelClosingFigures.apply(longer,new ScoreMeterChange(0,5,4)));
    }
}
