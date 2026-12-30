// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class MeasuredReleaseTest {
    private static ScoreNoteEvent tone(float x, int step, int beams, int marks) {
        return new ScoreNoteEvent(0, x, step, 0, 1, .5f - .01f * step, beams == 0, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0)
                .withStemDirection(1).withArticulations(NoteOrnament.withTremolo(0, marks));
    }

    private static List<ScoreNoteEvent> bar(int marks, float leading) {
        return List.of(tone(.34f, 0, 2, 0).withLeadingRest(leading), tone(.34f, 3, 2, 0).withLeadingRest(leading),
                tone(.58f, 0, 1, 0), tone(.58f, 3, 1, 0),
                tone(.84f, 0, 0, marks), tone(.84f, 3, 0, marks));
    }

    @Test public void measuredCarrierReservesItsWrittenSpanWhenShortByOneSlot() {
        for (var notes : List.of(bar(2, 0), bar(2, .25f))) {
            double[] expected = {.25, .25, .5, .5, 1, 1};
            for (int i = 0; i < notes.size(); i++)
                assertEquals(expected[i], ScoreNoteTiming.beatInMeasure(notes.get(i), notes, 2), 1e-6);
            for (var n : notes.subList(4, 6))
                assertEquals(1, ScoreNoteTiming.resolvedWrittenDurationBeats(n, notes, 2), 0);
        }
    }

    @Test public void absentOrConflictingMarksStillAllowBeamRecovery() {
        var plain = bar(0, 0);
        var mixed = new java.util.ArrayList<>(bar(2, 0));
        mixed.set(5, plain.get(5));
        for (var notes : List.of(plain, mixed))
            assertEquals(.5, ScoreNoteTiming.resolvedWrittenDurationBeats(notes.get(4), notes, 2), 0);
    }
}
