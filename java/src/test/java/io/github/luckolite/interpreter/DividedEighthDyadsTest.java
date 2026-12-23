// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class DividedEighthDyadsTest {
    private static ScoreNoteEvent note(float x, int step, int stem, int beams, int dots) {
        return new ScoreNoteEvent(0, x, step, 1, 2, .7f, false,
                dots, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(stem);
    }

    private static ScorePageInterpretation page(List<ScoreNoteEvent> notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .9f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 8)));
    }

    private static List<ScoreNoteEvent> dyads() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (float x : new float[] {.1f, .4f}) {
            notes.add(note(x, 0, -1, 0, 0));
            notes.add(note(x, 4, -1, 0, 0));
        }
        notes.add(note(.1f, 7, 1, 0, 0));
        for (int i = 0; i < 4; i++) notes.add(note(.4f + i * .15f, 8 - i, 1, 2, 0));
        return notes;
    }

    @Test public void inheritedMeterSelectsOnlyMatchingThreeEighthPlacements() {
        var row = dyads();
        var score = page(row).withMeterChanges(List.of());
        var placement = GrandStaffPulseClock.resolve(score).get(row.get(8));
        assertEquals(1.5, placement.span(), 0);
        try (var timing = ScoreNoteTiming.beginTimingSession(score)) {
            assertEquals(1.25, ScoreNoteTiming.beatInMeasure(row.get(8), row, 1.5f), 0);
            assertEquals(.5, ScoreNoteTiming.resolvedWrittenDurationBeats(row.get(0), row, 1.5f), 0);
            assertEquals(1, ScoreNoteTiming.resolvedWrittenDurationBeats(row.get(0), row, 4), 0);
        }
    }

    @Test public void movingVoiceAndRepeatedDyadsCloseSeparately() {
        var row = dyads();
        var result = GrandStaffPulseClock.resolve(page(row));
        assertEquals(9, result.size());
        assertEquals(.5, result.get(row.get(0)).duration(), 0);
        assertEquals(.5, result.get(row.get(2)).onset(), 0);
        assertEquals(1, result.get(row.get(2)).duration(), 0);
        assertEquals(.5, result.get(row.get(4)).duration(), 0);
        assertEquals(1.25, result.get(row.get(8)).onset(), 0);
    }

    @Test public void requireRepeatedPitchAndIntactRun() {
        var row = dyads();
        row.set(2, note(.4f, 2, -1, 0, 0));
        assertTrue(GrandStaffPulseClock.resolve(page(row)).isEmpty());
        row = dyads();
        row.set(6, note(.55f, 7, 1, 1, 0));
        assertTrue(GrandStaffPulseClock.resolve(page(row)).isEmpty());
    }

    @Test public void alignedRestBelongsToMovingVoice() {
        var row = List.of(note(.1f, 1, -1, 0, 1), note(.1f, 3, -1, 0, 1),
                note(.43f, 7, 1, 1, 0), note(.77f, 6, 1, 1, 0), note(.77f, 8, 1, 1, 0));
        var rest = new ScoreRestEvent(0, .11f, .65f, .04f, 1, 2, .5);
        var score = page(row).withRests(List.of(rest));
        var result = GrandStaffPulseClock.resolve(score);
        assertEquals(1.5, result.get(row.get(0)).duration(), 0);
        assertEquals(.5, result.get(row.get(2)).onset(), 0);
        for (var rejected : List.of(List.of(rest, rest),
                List.of(new ScoreRestEvent(0, .4f, .65f, .04f, 1, 2, .5)),
                List.of(new ScoreRestEvent(0, .1f, .65f, .04f, 1, 2, .25))))
            assertFalse(GrandStaffPulseClock.resolve(score.withRests(rejected)).containsKey(row.get(0)));
    }
}
