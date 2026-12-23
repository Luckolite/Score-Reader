// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public final class OnbeatChordsTest {
    @Test public void offbeatRestsPinIndependentChordAttacks() {
        for (int hand = 0; hand < 2; hand++) {
            var row = new ArrayList<ScoreNoteEvent>();
            var rests = new ArrayList<ScoreRestEvent>();
            var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            for (int beat = 0; beat < 3; beat++) {
                float x = .08f + .31f * beat;
                rests.add(new ScoreRestEvent(1, x, .5f, .1f, hand, 2, .5));
                for (int step : new int[]{2, 5}) {
                    row.add(new ScoreNoteEvent(1, x, step, 1 - hand, 2, .5f, false,
                            beat == 0 ? 1 : 0, beat == 1 ? 1 : 0, 2, beat == 1 ? 0 : 1));
                    row.add(new ScoreNoteEvent(1, x + .15f, step, hand, 2, .5f, false, 0, 1, 2, 0));
                }
            }
            RecurringPianoPulse.place(Map.of(1, row), Map.of(1, rests), out, false);
            assertEquals(1, out.get(row.get(0)).duration(), 0);
            assertEquals(1, out.get(row.get(4)).onset(), 0);
            assertEquals(1, out.get(row.get(4)).duration(), 0);
            out.clear();
            rests.set(1, new ScoreRestEvent(1, .53f, .5f, .1f, hand, 2, .5));
            RecurringPianoPulse.place(Map.of(1, row), Map.of(1, rests), out, false);
            assertNull(out.get(row.get(0)));
            assertNull(out.get(row.get(4)));
        }
    }

    @Test public void partiallyTiedOffbeatStillPlacesOtherHand() {
        var row = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int beat = 0; beat < 4; beat++) {
            float x = .05f + .24f * beat;
            if (beat != 1) rests.add(new ScoreRestEvent(1, x, .3f, .1f, 0, 2, .5));
            for (int step = 1; step <= 2; step++) {
                row.add(new ScoreNoteEvent(1, x, step, 1, 2, .7f, false,
                        0, beat == 3 ? 1 : 0, 2, beat == 3 ? 0 : 1));
                row.add(new ScoreNoteEvent(1, x + .12f, step, 0, 2, .3f,
                        beat == 1 && step == 1, 0, 1, 2, 0));
            }
        }
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        RecurringPianoPulse.place(Map.of(1, row), Map.of(1, rests), out, false);
        assertEquals(1, out.get(row.get(12)).duration(), 0);
        assertEquals(3, out.get(row.get(12)).onset(), 0);
    }
}
