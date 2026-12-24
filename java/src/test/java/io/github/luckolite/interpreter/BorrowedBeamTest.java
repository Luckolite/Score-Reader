// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class BorrowedBeamTest {
    private static ScoreNoteEvent note(float x, int stem, int step, int beams) {
        return new ScoreNoteEvent(0, x, step, 0, 2, .3f, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> notes(float start, int pitch) {
        var row = new ArrayList<ScoreNoteEvent>();
        row.add(note(start, 1, pitch, 2));
        row.add(note(.36f, 1, 5, 1));
        row.add(note(.52f, 1, 7, 1));
        row.add(note(.68f, 1, 5, 1));
        row.add(note(.84f, 1, 7, 1));
        row.add(note(start, -1, 1, 2));
        row.add(note(.12f, -1, 0, 2));
        row.add(note(.2f, -1, 1, 1));
        row.add(note(.36f, -1, 0, 1));
        row.add(note(.68f, -1, 0, 1));
        row.add(note(.84f, -1, 1, 1));
        return row;
    }

    private static IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement> resolve(List<ScoreNoteEvent> row) {
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        var rests = List.of(new ScoreRestEvent(0, .52f, .4f, .05f, 0, 2, .5));
        IndependentStemLines.place(row, rests, 3, out);
        return out;
    }

    @Test public void opposingSixteenthsDoNotShortenTheOpeningQuarter() {
        var row = notes(.04f, 5);
        var out = resolve(row);
        assertEquals(row.size(), out.size());
        assertEquals(1, out.get(row.get(0)).duration(), 0);
        assertEquals(1, out.get(row.get(1)).onset(), 0);
        assertEquals(.25, out.get(row.get(5)).duration(), 0);
    }

    @Test public void requireRepeatedPitchAndDoubleSpacing() {
        assertTrue(resolve(notes(.04f, 6)).isEmpty());
        assertTrue(resolve(notes(.16f, 5)).isEmpty());
    }
}
