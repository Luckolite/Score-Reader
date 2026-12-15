// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class OffbeatDyadsTest {
    @Test public void independentOffbeatPreservesQuarterAndSynchronousRun() {
        var notes = new ArrayList<>(List.of(
                note(.10f, 0, 0, 0, 1), note(.30f, 0, 4, 1, -1), note(.31f, 0, 6, 1, -1),
                note(.50f, 0, 1, 2, 1), note(.64f, 0, 2, 2, 1), note(.82f, 0, 3, 1, 1),
                note(.10f, 1, 2, 0, 1), note(.50f, 1, 1, 2, -1), note(.64f, 1, 2, 2, -1),
                note(.82f, 1, 3, 1, -1)));
        var score = score(notes);
        var projected = ScoreRhythmProjection.resolve(score, notes, 2);
        double[] times = {0, .5, .5, 1, 1.25, 1.5, 0, 1, 1.25, 1.5};
        for (int i = 0; i < times.length; i++)
            assertEquals(times[i], projected.get(i).onsetBeats(), 0);
        assertEquals(1, projected.get(0).durationBeats(), 0);
        assertTrue(ShortSixteenthMeasure.opposedPulses(score.withMeterChanges(List.of())).isEmpty());
        notes.set(1, note(.12f, 0, 4, 1, -1));
        assertTrue(ShortSixteenthMeasure.opposedPulses(score(notes)).isEmpty());
    }

    @Test public void closingOctaveNeedsAnAlignedQuarter() {
        var notes = new ArrayList<>(List.of(
                note(.10f, 0, 0, 1, 1), note(.30f, 0, 1, 1, 1), note(.50f, 0, 2, 0, 1),
                note(.75f, 0, 4, 1, -1), note(.75f, 0, 6, 1, -1),
                note(.10f, 1, 3, 1, -1), note(.30f, 1, 5, 1, -1),
                note(.50f, 1, 7, 0, -1), note(.50f, 1, 0, 1, 0)));
        assertEquals(1, ScoreRhythmProjection.resolve(score(notes), notes, 2).get(8).durationBeats(), 0);
        notes.set(7, note(.50f, 1, 6, 0, -1));
        assertTrue(ShortSixteenthMeasure.opposedPulses(score(notes)).isEmpty());
    }

    private static ScorePageInterpretation score(List<ScoreNoteEvent> notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(.05f, .90f, .1f, .9f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
    }

    private static ScoreNoteEvent note(float x, int staff, int step, int beams, int stem) {
        return new ScoreNoteEvent(0, x, step, staff, 2, .3f + .4f * staff - step * .01f,
                false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0,
                1, 0, 0, staff == 0 ? 30 : 18, false, 0, false, 0, 0, 1, stem,
                ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }
}
