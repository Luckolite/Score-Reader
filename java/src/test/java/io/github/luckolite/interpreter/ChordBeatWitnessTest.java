// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ChordBeatWitnessTest {
    private static final int W = 1000, H = 200;
    private final byte[] ink = new byte[W*H];
    private static ScoreNoteEvent note(int m, float x, int step, int beam, int dots) {
        return new ScoreNoteEvent(m,x,step,0,1,(140-step*10)/(float)H,false,dots,beam,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,beam == 0 ? 1 : 0).withStemDirection(-1);
    }

    private ScorePageInterpretation sample(boolean hooks) {
        Arrays.fill(ink,(byte)255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m=0; m<2; m++) {
            for (int i=0; i<5; i++) {
                float x = .1f+i*.19f;
                notes.add(note(m,x,4,i==2?2:0,i==1?1:0));
                if (i != 2) notes.add(note(m,x,6,0,0));
            }
            for (int y=141; y<150; y++) Arrays.fill(ink,y*W+m*500+145,y*W+m*500+240,(byte)0);
            if (hooks || m == 0) for (int y=121; y<130; y++)
                Arrays.fill(ink,y*W+m*500+204,y*W+m*500+240,(byte)0);
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,.5f,.1f,.9f),
                new MeasureRegion(.5f,1,.1f,.9f)),notes).withMeterChanges(List.of(new ScoreMeterChange(0,4,4)));
    }

    @Test public void repeatedHooksAndDotsCloseTheVoiceWithoutSeparatingChordMembers() {
        var score = ChordBeatWitness.apply(sample(true),ink,W,H);
        assertEquals(1,score.notes().get(3).augmentationDots());
        assertEquals(1,score.notes().get(3).beamCount());
        var plan = new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        ChordBeatWitness.place(score.notes().subList(0,9),plan);
        assertEquals(9,plan.size());
        assertEquals(1.75,plan.get(score.notes().get(4)).onset(),0);
        assertEquals(3,plan.get(score.notes().get(8)).onset(),0);
    }

    @Test public void unconfirmedHookOrRaggedMemberVeto() {
        var score = sample(false);
        assertSame(score,ChordBeatWitness.apply(score,ink,W,H));
        var plan = new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        ChordBeatWitness.place(score.notes().subList(0,9),plan);
        assertTrue(plan.isEmpty());
    }

    @Test public void tripleColumnsUseOneBeatForTheWholeGroup() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i=0; i<6; i++) for (int step : new int[]{2,5}) {
            var n = note(0,.1f+i*.15f,step,i<3?1:0,0);
            notes.add(i<3 ? n.withTupletRatio(3,2) : n);
        }
        var plan = new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        ChordBeatWitness.place(notes,plan);
        assertEquals(12,plan.size());
        assertEquals(1,plan.get(notes.get(6)).onset(),.0001);
        assertEquals(3,plan.get(notes.get(11)).onset(),.0001);
    }
}
