// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OffbeatContinuationTest {
    private static ScoreNoteEvent note(int m, float x, int hand, int step, int beams, int stem) {
        return new ScoreNoteEvent(m,x,step,hand,2,hand==0?.3f:.7f,false,0,beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,beams==0?1:0).withStemDirection(stem);
    }

    private static ScorePageInterpretation sample(boolean duplicate, int innerStem, int endStem) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        var bars = new ArrayList<MeasureRegion>();
        for (int m=0;m<4;m++) {
            bars.add(new MeasureRegion(m*.25f,(m+1)*.25f,0,1));
            notes.add(note(m,.1f,1,0,1,1));
            notes.add(note(m,.32f,1,5,m==3?1:0,1));
            notes.add(note(m,.76f,1,4,1,1));
            notes.add(note(m,.32f,0,m==2 || m==1&&!duplicate?9:8,0,1));
            notes.add(note(m,.32f,0,6,m==3?0:1,m==3?innerStem:-1));
            notes.add(note(m,.32f,0,4,1,-1));
            notes.add(note(m,.54f,0,1,1,-1));
            if (m<3) rests.add(new ScoreRestEvent(m,.1f,.25f,.05f,0,2,.5));
            else {
                notes.add(note(m,.54f,1,1,1,1));
                notes.add(note(m,.76f,0,10,1,1));
                notes.add(note(m,.76f,0,2,1,endStem));
            }
        }
        return new ScorePageInterpretation(bars,notes).withRests(rests)
                .withMeterChanges(List.of(new ScoreMeterChange(0,2,4)));
    }

    @Test public void onlyCarryRepeatedVoiceToUnclaimedMiddleHead() {
        var page=sample(true,0,-1);
        var pulse=GrandStaffPulseClock.resolve(page).get(page.notes().get(25));
        assertEquals(.5,pulse.onset(),0);
        assertEquals(.5,pulse.duration(),0);
        for (var control:List.of(sample(false,0,-1),sample(true,1,-1),sample(true,0,1)))
            assertFalse(GrandStaffPulseClock.resolve(control).containsKey(control.notes().get(25)));
    }
}
