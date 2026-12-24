// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class SubdividedPulseTest {
    private static ScoreNoteEvent note(int staff, float x, int step, int stem, int beams) {
        return new ScoreNoteEvent(0, x, step, staff, 2, .25f + staff * .4f, false,
                0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> row(boolean release) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(0, .08f, 7, 1, 2));
        notes.add(note(0, .18f, 8, 1, 2));
        notes.add(note(0, .28f, 10, 1, 2));
        notes.add(note(0, .38f, 8, 0, 0));
        notes.add(note(0, .48f, 7, 0, 0));
        for (float x : new float[]{.08f, .48f, .74f}) {
            int beams = x > .1f && release ? 1 : 0;
            notes.add(note(0, x, 2, -1, beams));
            notes.add(note(1, x, 3, -1, beams));
            notes.add(note(1, x, 5, -1, beams));
        }
        if (release) notes.add(note(0, .87f, 8, 1, 1));
        return notes;
    }

    private static Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> resolve(List<ScoreNoteEvent> row, float x) {
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        List<ScoreRestEvent> rests = x == 0 ? List.of() : List.of(new ScoreRestEvent(0, x, .7f, .05f, 1, 2, .5));
        RecurringPianoPulse.place(Map.of(0, row), Map.of(0, rests), out, false);
        return out;
    }

    @Test public void melodySustainsAcrossRepeatedChords() {
        var row = row(false);
        var out = resolve(row, 0);
        assertEquals(.25, out.get(row.get(3)).duration(), 0);
        assertEquals(2, out.get(row.get(4)).duration(), 0);
    }

    @Test public void restSupportsSeparateRelease() {
        var row = row(true);
        var out = resolve(row, .87f);
        assertEquals(1.5, out.get(row.get(4)).duration(), 0);
        assertEquals(2, out.get(row.get(12)).onset(), 0);
        assertEquals(2.5, out.get(row.get(14)).onset(), 0);
        assertFalse(resolve(row, .63f).containsKey(row.get(4)));
        row.set(2, note(0, .28f, 10, 0, 0));
        assertFalse(resolve(row, .87f).containsKey(row.get(4)));
    }
}
