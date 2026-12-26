// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class MixedOpeningClockTest {
    private static List<ScoreNoteEvent> phrase(int[] beams, float[] positions) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < beams.length; i++) {
            int beam = beams[i];
            notes.add(new ScoreNoteEvent(1, positions[i], 2 + i % 3, 1, 4, .4f, false, 0, beam,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beam == 0 ? 1 : 0)
                    .withStemDirection(i < 3 ? 1 : 0));
        }
        return notes;
    }

    @Test public void uncertainTailDoesNotRewriteIsolatedMixedPulse() {
        for (int[] beams : List.of(new int[]{1,2,2,0,0,0,0,0}, new int[]{2,1,2,0,0,0,0,0},
                new int[]{2,2,1,0,0,0,2,0})) {
            var notes = phrase(beams, beams[2] == 1
                    ? new float[]{.01f,.07f,.14f,.25f,.34f,.43f,.62f,.78f}
                    : new float[]{.02f,.08f,.15f,.27f,.35f,.45f,.57f,.74f});
            try (var session = ScoreNoteTiming.beginTimingSession()) {
                double onset = 0;
                for (int i = 0; i < 3; i++) {
                    var note = notes.get(i);
                    double duration = beams[i] == 1 ? .5 : .25;
                    assertEquals(onset, ScoreNoteTiming.beatInMeasure(note, notes, 4), 0);
                    assertEquals(duration, ScoreNoteTiming.resolvedWrittenDurationBeats(note, notes, 4), 0);
                    onset += duration;
                }
                assertEquals(onset, ScoreNoteTiming.beatInMeasure(notes.get(3), notes, 4), 0);
            }
        }
    }

    @Test public void requiresIndependentBeamAndBoundaryEvidence() {
        var notes = phrase(new int[]{1,2,2,0,0,0,0,0}, new float[]{.02f,.08f,.15f,.27f,.35f,.45f,.57f,.74f});
        var first = notes.get(0);
        var middle = notes.get(1);
        for (var change : List.of(middle.withStemDirection(-1), middle.withStemDirection(0),
                middle.withFollowingRest(.25f), middle.withTupletRatio(3,2), middle.withBeamCount(1),
                middle.withBeamDotsAndStem(2,1,1))) {
            notes.set(1, change);
            assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.mixedOpeningOnset(first, notes, 4)));
        }
        notes.set(1, middle);
        assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.mixedOpeningOnset(first, notes, 3)));
        notes.set(3, notes.get(3).withStemDirection(1));
        assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.mixedOpeningOnset(first, notes, 4)));
    }
}
