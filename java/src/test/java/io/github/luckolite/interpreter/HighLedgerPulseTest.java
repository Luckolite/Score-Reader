// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class HighLedgerPulseTest {
    private static final int W = 1200, H = 200;
    private final byte[] ink = new byte[W*H];

    private void rect(int x, int y, int w, int h) {
        for (int i=y; i<y+h; i++) Arrays.fill(ink,i*W+x,i*W+x+w,(byte)0);
    }

    private void rails(int x, int span, boolean both) {
        rect(x,115,span,8);
        if (both) rect(x,131,span,8);
    }

    private static ScoreNoteEvent head(int m, int x) {
        return new ScoreNoteEvent(m,x/400f,12,0,1,.1f,false,0,1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0);
    }

    private ScorePageInterpretation sample(boolean both, boolean clipped) {
        Arrays.fill(ink,(byte)255);
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(head(0,40));
        rect(40,20,3,107);
        for (int i=0; i<4; i++) notes.add(head(0,160+60*i));
        rails(160,180,true);
        for (int i=0; i<8; i++) notes.add(head(1,42+45*i));
        rails(442,135,true);
        rails(622,135,both);
        if (clipped) rect(841,0,3,114);
        for (int i=0; i<4; i++) {
            if (i!=2) notes.add(head(2,160+60*i));
            rect(960+60*i,0,3,138);
        }
        rails(960,180,true);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1f/3,.1f,.9f),
                new MeasureRegion(1f/3,2f/3,.1f,.9f),new MeasureRegion(2f/3,1,.1f,.9f)),notes);
    }

    @Test public void independentPairedBandsProveDupleAndRetainVacantSlots() {
        var score = HighLedgerPulse.apply(sample(true,true),ink,W,H);
        assertEquals(List.of(new ScoreMeterChange(0,2,4)),score.meterChanges());
        assertEquals(16,score.notes().size());
        assertEquals(1,score.notes().get(0).unbeamedDurationBeats(),0);
        assertEquals(2,score.notes().get(5).beamCount());
        assertEquals(1,score.notes().get(13).leadingRestBeats(),0);
        assertEquals(.25,score.notes().get(14).followingRestBeats(),0);
        assertTrue(score.rests().isEmpty());
    }

    @Test public void missingBandsOrExplicitMeterVetoAndMissingShaftNeverCreatesSilence() {
        var score = sample(false,true);
        assertSame(score,HighLedgerPulse.apply(score,ink,W,H));
        score = sample(true,true).withMeterChanges(List.of(new ScoreMeterChange(0,4,4)));
        assertSame(score,HighLedgerPulse.apply(score,ink,W,H));
        var partial = HighLedgerPulse.apply(sample(true,false),ink,W,H);
        assertEquals(0,partial.notes().get(13).leadingRestBeats(),0);
        assertEquals(0,partial.notes().get(14).followingRestBeats(),0);
    }
}
