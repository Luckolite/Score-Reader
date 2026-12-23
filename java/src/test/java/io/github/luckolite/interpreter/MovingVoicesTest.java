// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public final class MovingVoicesTest {
    private static ScoreNoteEvent note(float x, int hand, int stem, int beams) {
        return new ScoreNoteEvent(1, x, 2 + stem, hand, 2, hand == 0 ? .3f : .7f,
                false, 0, beams, 2, beams == 0 ? 1 : 0).withStemDirection(stem);
    }

    @Test public void steadyEighthsAnchorRunningAndHeldVoicesInTripleTime() {
        for (int hand = 0; hand < 2; hand++) {
            var row = new ArrayList<ScoreNoteEvent>();
            for (int i = 0; i < 6; i++) {
                float x = .1f + .15f * i;
                row.add(note(x, hand, 1, 1));
                row.add(note(x, 1 - hand, -1, i == 4 ? 2 : 1));
            }
            var held = note(.1f, 1 - hand, 1, 0);
            var turn = note(.775f, 1 - hand, -1, 2);
            row.add(held);
            row.add(note(.55f, 1 - hand, 1, 0));
            row.add(turn);
            var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            RecurringPianoPulse.place(Map.of(1, row), Map.of(), out, false);
            assertEquals(1.5, out.get(held).duration(), 0);
            assertEquals(2.25, out.get(turn).onset(), 0);
            assertEquals(.25, out.get(turn).duration(), 0);
            assertEquals(3, out.get(turn).span(), 0);
            out.clear();
            var rest = new ScoreRestEvent(1, .29f, .3f, .1f, hand, 2, .5);
            RecurringPianoPulse.place(Map.of(1, row), Map.of(1, List.of(rest)), out, false);
            assertTrue(out.isEmpty());
            row.set(row.size() - 1, turn.withStemDirection(1));
            RecurringPianoPulse.place(Map.of(1, row), Map.of(), out, false);
            assertTrue(out.isEmpty());
            row.remove(0);
            row.set(row.size() - 1, turn);
            RecurringPianoPulse.place(Map.of(1, row), Map.of(), out, false);
            assertTrue(out.isEmpty());
        }
    }
}
