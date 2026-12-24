// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class TerminalFlagTest {
    private static ScoreNoteEvent note(int staff, float x, int step, int stem, int beams) {
        return new ScoreNoteEvent(0, x, step, staff, 2, .25f + staff * .4f, false,
                0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> row(int initialBeam) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(0, .17f, 1, 0, initialBeam));
        notes.add(note(0, .77f, 9, 1, 1));
        for (float x : new float[]{.17f, .37f, .57f, .77f}) {
            for (int hand = 0; hand < 2; hand++) {
                notes.add(note(hand, x, 3, -1, 0));
                notes.add(note(hand, x, 5, -1, 0));
            }
        }
        return notes;
    }

    @Test public void fullPulseAndPriorFlagSupportFinalQuarter() {
        var notes = row(2);
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        PairedChordSequence.place(notes, out, 4);
        assertEquals(1, out.get(notes.get(0)).duration(), 0);
        assertEquals(1, out.get(notes.get(1)).duration(), 0);
        assertEquals(3, out.get(notes.get(1)).onset(), 0);
    }

    @Test public void preserveIndependentEndingWhenPriorPulseIsClean() {
        var notes = row(0);
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        PairedChordSequence.place(notes, out, 4);
        assertFalse(out.containsKey(notes.get(1)));
    }
}
