// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CrossingEighthDyadsTest {
    private static ScoreNoteEvent note(float x, int step, int stem, int beams, int dots) {
        return new ScoreNoteEvent(0, x, step, 1, 2, .7f, false, dots, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(stem);
    }

    private static boolean restored(int dots, int lastStep, boolean crossing) {
        var a = new ScoreNoteEvent(0, .1f, 2, 0, 2, .31f, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1);
        var chord = note(.61f, 3, -1, 0, 0);
        var melody = note(.38f, 9, 1, 1, dots).withCrossStaffBeam();
        var row = List.of(note(.1f, 3, -1, 0, 0), crossing ? a.withCrossStaffBeam() : a,
                note(.11f, -1, -1, 0, 0), melody, chord, note(.62f, lastStep, -1, 1, 0),
                note(.82f, 7, 1, 2, 0));
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        DividedEighthDyads.place(row, out);
        assertFalse(out.containsKey(melody));
        return new GrandStaffPulseClock.Placement(1, .5, 1.5f).equals(out.get(chord));
    }

    @Test public void repeatedDyadUnderDottedMelody() {
        assertTrue(restored(1, -1, true));
    }

    @Test public void requireFullCrossStaffLineAndRepeatedPitches() {
        assertFalse(restored(0, -1, true));
        assertFalse(restored(1, 0, true));
        assertFalse(restored(1, -1, false));
    }
}
