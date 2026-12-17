// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class PrintedAttackBoundaryTest {
    private static ScoreNoteEvent quarter(float x, int step) {
        return new ScoreNoteEvent(0, x, step, 0, 1, .4f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, ScoreNoteEvent.DURATION_QUARTER);
    }

    @Test
    public void denseLateAttacksStayOrderedOnWrittenSubdivisions() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 19; i++) notes.add(quarter(i == 0 ? .03f : .22f + i * .04f, i % 7));
        double previous = -1;
        for (var note : notes) {
            double at = ScoreNoteTiming.beatInMeasure(note, notes, 4f);
            assertTrue(at > previous && at < 4);
            assertEquals(Math.rint(at * 8), at * 8, 1e-6);
            previous = at;
        }
    }

    @Test
    public void incompleteVoiceCannotPlaceItsLastChordInTheNextBar() {
        var notes = List.of(quarter(.1f, 3), quarter(.78f, 2), quarter(.98f, 3), quarter(.98f, 5));
        double previous = ScoreNoteTiming.beatInMeasure(notes.get(1), notes, 4f);
        double at = ScoreNoteTiming.beatInMeasure(notes.get(2), notes, 4f);
        assertTrue(at > previous && at < 4);
        assertEquals(at, ScoreNoteTiming.beatInMeasure(notes.get(3), notes, 4f), 0);
    }

    @Test
    public void evenlySpacedLateBeamKeepsItsFullLastValue() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 4; i++) {
            notes.add(new ScoreNoteEvent(0, .65f + .098f * i, 2 * i, 0, 1, .4f, false, 0, 1));
        }
        for (int i = 0; i < 4; i++)
            assertEquals(2.5 + .5 * i, ScoreNoteTiming.beatInMeasure(notes.get(i), notes, 4.5f), 0);
        var groups = ScoreWrittenAttackClock.buildRhythmGroups(notes);
        assertTrue(Double.isNaN(ScoreRhythmGeometry.contiguousTailRunStart(
                groups, new double[] {.5, .5, .5, .5}, 4)));
        notes.set(2, new ScoreNoteEvent(0, .79f, 4, 0, 1, .4f, false, 0, 1));
        assertTrue(Double.isNaN(ScoreRhythmGeometry.contiguousTailRunStart(
                ScoreWrittenAttackClock.buildRhythmGroups(notes), new double[] {.5, .5, .5, .5}, 4.5)));
    }
}
