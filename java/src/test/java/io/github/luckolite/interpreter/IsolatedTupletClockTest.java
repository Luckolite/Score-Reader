// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class IsolatedTupletClockTest {
    private static List<ScoreNoteEvent> row(int actual, int normal, int mode) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < actual; i++) {
            float x = switch (mode) {
                case 0 -> (float) i / actual;
                case 1 -> (56f + 28 * i) / (128f + 28 * (actual - 1));
                default -> i * normal / (16f * actual);
            };
            notes.add(new ScoreNoteEvent(0, x, i, 0, 1, .3f, false, 0, 2,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withBeamAndStem(2, 1)
                    .withTupletRatio(actual, normal));
        }
        if (mode == 2)
            for (int i = normal; i < 16; i++)
                notes.add(new ScoreNoteEvent(0, i / 16f, i, 0, 1, .3f, false, 0, 2,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withBeamAndStem(2, 1));
        return notes;
    }

    @Test public void completeRunOwnsOneClockEvenWhenItDoesNotFillFourBeats() {
        for (int[] pair : new int[][] {{3,4}, {4,3}, {6,5}, {5,4}, {6,4}, {7,4}, {3,2}, {3,7}, {6,7}})
            for (int mode = 0; mode <= 2; mode++) {
                var notes = row(pair[0], pair[1], mode);
                double beat = 0;
                for (var note : notes) {
                    double span = note.tupletDivisor() == 1 ? .25 : pair[1] / (4.0 * pair[0]);
                    var placement = ScoreNoteTiming.writtenPlacement(note, notes, 4).orElseThrow();
                    assertEquals(beat, placement.onsetBeats(), 1e-7);
                    assertEquals(span, placement.durationBeats(), 1e-7);
                    assertEquals(beat, ScoreNoteTiming.beatInMeasure(note, notes, 4), 1e-7);
                    beat += span;
                }
                if (mode == 2) assertEquals(4, beat, 1e-7);
            }
    }

    @Test public void leadingRestKeepsItsTime() {
        var notes = row(6, 5, 0);
        notes.set(0, notes.get(0).withLeadingRest(1));
        assertEquals(1, ScoreNoteTiming.beatInMeasure(notes.get(0), notes, 4), 1e-7);
    }
}
