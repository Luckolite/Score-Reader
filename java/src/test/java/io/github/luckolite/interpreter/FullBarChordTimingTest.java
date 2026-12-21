// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.List;
import org.junit.Test;

public class FullBarChordTimingTest {
    private static ScoreNoteEvent note(float x, int staff, int step, float duration) {
        return new ScoreNoteEvent(0, x, step, staff, 2, staff == 0 ? .3f : .7f,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration)
                .withStemDirection(staff == 0 ? -1 : 1);
    }

    @Test public void offsetHalfNoteChordOccupiesTheWholeDupleBar() {
        var notes = List.of(note(.40f, 0, 4, 2), note(.42f, 0, 7, 2),
                note(.43f, 0, 2, 2), note(.44f, 1, 3, 2));
        for (var note : notes) assertEquals(0, ScoreNoteTiming.beatInMeasure(note, notes, 2), 1e-6);
    }

    @Test public void separateWrittenAttacksKeepTheirClock() {
        var first = note(.1f, 0, 5, 1);
        var second = note(.6f, 0, 3, 1);
        assertEquals(1, ScoreNoteTiming.beatInMeasure(second, List.of(first, second), 2), 1e-6);
    }
}
