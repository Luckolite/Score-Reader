// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class UnisonSixteenthsTest {
    private static ScoreNoteEvent note(int hand, int step, int stem, float x, int beams) {
        return new ScoreNoteEvent(0, x, step, hand, 2, .2f + hand * .4f, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> run(int heldStep, boolean complete) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 8; i++) {
            int hand = i < 4 ? 1 : 0;
            var n = note(hand, 3 + i, hand == 1 ? 1 : -1, .06f + .08f * i, 2);
            if (i == 3 || complete && i == 4) n = n.withCrossStaffBeam();
            notes.add(n);
        }
        notes.add(note(1, heldStep, -1, .06f, 0));
        notes.add(note(0, 12, -1, .70f, 0));
        notes.add(note(1, -4, 1, .70f, 2).withFollowingRest(1));
        return notes;
    }

    private static IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement> resolve(List<ScoreNoteEvent> row) {
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        CrossStaffTupletRun.unisonSixteenths(row, List.of(new ScoreRestEvent(0, .90f, .2f, .04f, 0, 2, 1),
                new ScoreRestEvent(0, .90f, .6f, .04f, 1, 2, 1)), out);
        return out;
    }

    @Test public void unisonAndCrossingLeadToAlignedRelease() {
        var notes = run(3, true);
        var out = resolve(notes);
        assertEquals(1.75, out.get(notes.get(7)).onset(), 0);
        assertEquals(2, out.get(notes.get(9)).onset(), 0);
        assertEquals(2, out.get(notes.get(10)).onset(), 0);
        assertEquals(1, out.get(notes.get(10)).duration(), 0);
    }

    @Test public void bothBoundaryHeadsAndTheUnisonAreRequired() {
        assertTrue(resolve(run(3, false)).isEmpty());
        assertTrue(resolve(run(2, true)).isEmpty());
    }
}
