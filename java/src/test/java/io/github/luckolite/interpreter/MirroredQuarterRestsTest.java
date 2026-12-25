// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class MirroredQuarterRestsTest {
    private ScorePageInterpretation sample(boolean full) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < 4; i++) {
            float y = .1f + i * .2f;
            if (i < 2) notes.add(new ScoreNoteEvent(0, .5f, 3, i, 4, y, false, 0, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1));
            else rests.add(new ScoreRestEvent(0, .5f, y, .02f, i, 4, .5));
            notes.add(new ScoreNoteEvent(1, i < 2 ? .1f : .8f, 5, i, 4, y, false, 0, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1));
            rests.add(new ScoreRestEvent(1, .43f, y, .02f, i, 4, .5));
            if (full || i != 3) rests.add(new ScoreRestEvent(1, i < 2 ? .8f : .1f, y, .02f, i, 4, .5));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .2f, 0, 1),
                new MeasureRegion(.2f, 1, 0, 1)), notes).withRests(rests)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
    }
    @Test public void mirroredRestsCloseOpposingVoicesAndOpening() {
        var s = MirroredQuarterRests.apply(sample(true));
        assertTrue(s.openingPickup());
        assertTrue(s.rests().stream().allMatch(r -> r.durationBeats() == 1));
        assertEquals(2, s.notes().get(5).leadingRestBeats(), 0);
    }
    @Test public void incompleteEntranceLeavesPageAlone() {
        var s = sample(false);
        assertSame(s, MirroredQuarterRests.apply(s));
    }
}
