// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PairedBeamPulsesTest {
    private static final int W = 800, H = 200;
    private final byte[] ink = new byte[W*H];

    private void beam(int x, int y, int span) {
        for (int i=y; i<y+7; i++) Arrays.fill(ink,i*W+x,i*W+x+span,(byte)0);
    }

    private static ScoreNoteEvent head(int m, float x, int step, int flags) {
        return new ScoreNoteEvent(m,x,step,0,1,(140-10*step)/(float)H,false,
                0,flags,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,flags == 0 ? 1 : 0).withStemDirection(-1);
    }

    private ScorePageInterpretation sample(boolean secondary) {
        Arrays.fill(ink,(byte)255);
        var notes = new ArrayList<ScoreNoteEvent>();
        var bars = new ArrayList<MeasureRegion>();
        for (int m=0; m<4; m++) {
            int x = m*200+25;
            bars.add(new MeasureRegion(.25f*m,.25f*(m+1),.1f,.9f));
            for (int i=0; i<4; i++) for (int step : new int[]{4,6})
                notes.add(head(m,.125f+i*.25f,step,0));
            beam(x,127,51);
            if (m == 1) {
                if (secondary) beam(x,141,51);
                for (int k=0;k<16;k++) beam(x+150+k,122-k,1);
            } else beam(x+100,127,51);
        }
        return new ScorePageInterpretation(bars,notes).withMeterChanges(List.of(new ScoreMeterChange(3,2,4)));
    }

    @Test public void confirmingDistinctSubdivisionsKeepsPrintedSign() {
        var s = PairedBeamPulses.apply(sample(true),ink,W,H);
        assertEquals(List.of(new ScoreMeterChange(0,2,4),new ScoreMeterChange(3,2,4)),s.meterChanges());
        assertEquals(2,s.notes().get(8).beamCount());
        assertEquals(0,s.notes().get(12).beamCount());
        assertEquals(1,s.notes().get(15).beamCount());
    }

    @Test public void oneSubdivisionAloneCannotExtendTheSign() {
        var s = sample(false);
        assertSame(s,PairedBeamPulses.apply(s,ink,W,H));
    }

    @Test public void opposedChordMembersVetoAClosedDupleLane() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i=0; i<6; i++) for (int step : new int[]{2,4})
            notes.add(head(0,.12f+i*.15f,step,i==0 || i==5 ? 1 : 2));
        var plan = new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        PairedBeamPulses.place(notes,plan);
        assertEquals(12,plan.size());
        assertEquals(1.5,plan.get(notes.get(11)).onset(),0);
        plan.clear();
        notes.set(8,notes.get(8).withStemDirection(1));
        PairedBeamPulses.place(notes,plan);
        assertTrue(plan.isEmpty());
    }
}
