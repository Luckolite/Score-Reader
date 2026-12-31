// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpposedPickupTest {
    private static ScoreNoteEvent attack(int staff, float x, int step, int direction) {
        return new ScoreNoteEvent(0, x, step, staff, 3, .2f + staff * .25f, false, 0, 2)
                .withClef(30).withStemDirection(direction);
    }

    private static ScoreNoteEvent hold(int staff, boolean tied) {
        return new ScoreNoteEvent(0, .09f, 8, staff, 3, .2f + staff * .25f, tied, 1,
                0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, ScoreNoteEvent.DURATION_QUARTER)
                .withClef(30).withStemDirection(staff == 0 ? -1 : 1);
    }

    private static List<ScoreNoteEvent> bar() {
        return new ArrayList<>(List.of(hold(0, true), attack(0, .54f, 2, 1),
                attack(0, .70f, 7, -1), attack(0, .86f, 5, -1), hold(1, true),
                attack(1, .71f, 7, 1), attack(1, .85f, 5, 1)));
    }

    @Test public void alignsBothClosingColumnsWithoutShorteningTheTie() {
        var notes = bar();
        var before = List.copyOf(notes);
        double[] starts = {0, 1.25, 1.5, 1.75};
        for (int i = 0; i < 4; i++) {
            var note = notes.get(i);
            var written = ScoreNoteTiming.writtenPlacement(note, notes, 2).orElseThrow();
            assertFalse(written.grace());
            assertEquals(starts[i], written.onsetBeats(), 0);
            assertEquals(i == 0 ? 1.5 : .25, written.durationBeats(), 0);
            assertTrue(written.onsetBeats() + written.durationBeats() <= 2);
        }
        assertEquals(before, notes);
    }

    private static void rejects(List<ScoreNoteEvent> notes) {
        for (int i = 1; i < 4; i++)
            assertTrue(Double.isNaN(ScoreNoteTiming.opposedPickup(notes.get(i), notes)));
    }

    @Test public void requiresBothAnchorsAndAnOpposedIsolatedPickup() {
        var notes = bar();
        notes.remove(6);
        rejects(notes);
        notes = bar();
        notes.set(6, attack(1, .78f, 5, 1));
        rejects(notes);
        notes = bar();
        notes.set(5, attack(1, .71f, 8, 1));
        rejects(notes);
        notes = bar();
        notes.set(1, attack(0, .54f, 2, -1));
        rejects(notes);
        notes = bar();
        notes.add(attack(1, .54f, 2, 1));
        rejects(notes);
        notes = bar();
        notes.set(0, hold(0, false));
        rejects(notes);
    }

    @Test public void respectsExpressMarkingsAndTuplets() {
        for (int index : new int[]{0, 1, 2, 3, 4, 5, 6}) {
            var notes = bar();
            notes.set(index, notes.get(index).withArticulations(NoteArticulation.ACCENT));
            rejects(notes);
            notes = bar();
            notes.set(index, notes.get(index).withTupletRatio(3, 2));
            rejects(notes);
        }
    }
}
