// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import org.junit.Test;
import static org.junit.Assert.*;

public class AlignedReleaseTest {
    private final ArrayList<ScoreNoteEvent> main = new ArrayList<>();
    private final ArrayList<ScoreNoteEvent> other = new ArrayList<>();

    public AlignedReleaseTest() {
        for (int i = 0; i < 8; i++) {
            float x = .08f+.12f*i;
            other.add(new ScoreNoteEvent(0,x,1,1,4,.4f,false,0,1,2,0).withStemDirection(-1));
            if (i < 5) main.add(new ScoreNoteEvent(0,x,2,0,4,.2f,false,0,i==4?0:1,2,i==4?1:0)
                    .withStemDirection(1));
        }
    }

    @Test public void lastQuarterAndEighthGridMustAgree() {
        assertTrue(RepeatedQuarterRests.alignedRelease(main,other,250,12));
        main.set(4,main.get(4).withBeamAndStem(1,1,0));
        assertFalse(RepeatedQuarterRests.alignedRelease(main,other,250,12));
    }

    @Test public void independentRhythmOrShortGridAbstains() {
        other.set(2,other.get(2).withPositionInMeasure(.36f));
        assertFalse(RepeatedQuarterRests.alignedRelease(main,other,250,12));
        assertFalse(RepeatedQuarterRests.alignedRelease(main,null,250,12));
    }
}
