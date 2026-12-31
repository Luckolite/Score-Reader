// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RestLedParallelTest {
    private static ScoreNoteEvent head(float x, int step, int stem) {
        return new ScoreNoteEvent(1, x, step, 1, 3, .5f - .01f * step, false, 0, 0)
                .withBeamAndStem(0, stem, stem > 0 ? 2 : 1);
    }

    private static List<ScoreNoteEvent> voices(float offset, float lead) {
        return List.of(head(.17f, 7, 1), head(.46f, 4, -1).withLeadingRest(1),
                head(.47f, -2, -1).withLeadingRest(lead), head(.65f, 5, 1),
                head(.65f + offset, 2, -1), head(.66f, -1, -1), head(.87f, 1, -1));
    }

    @Test public void completeVoicesKeepTheSameClockAcrossRegistrationShifts() {
        for (float delta : new float[]{0, .004f, .009f}) {
            var notes = voices(delta, 1);
            int[] expected = {0, 1, 1, 2, 2, 2, 3};
            for (int i = 0; i < notes.size(); i++)
                assertEquals(expected[i], ScoreNoteTiming.beatInMeasure(notes.get(i), notes, 4), .0001);
        }
    }

    @Test public void inconsistentRestOrIncompleteVoiceCannotClaimTheClock() {
        var full = voices(.01f, 1);
        for (var notes : List.of(voices(0, 0), full.subList(0, 6), voices(.07f, 1)))
            assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.restLedParallelOnset(notes.get(1), notes, 4)));
    }
}
