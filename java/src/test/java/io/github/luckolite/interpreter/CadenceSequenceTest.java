// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class CadenceSequenceTest {
    private static ScoreNoteEvent note(int i, float position, int beams, boolean tie) {
        return new ScoreNoteEvent(2, position, i + 2, 0, 1, .25f, tie, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
    }

    private static ScorePageInterpretation page(int length, List<ScoreNoteEvent> notes) {
        return new ScorePageInterpretation(List.of(
                new MeasureRegion(.02f, .15f, .1f, .4f),
                new MeasureRegion(.18f, .65f, .1f, .4f),
                new MeasureRegion(.68f, .9f, .1f, .4f, length)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4), new ScoreMeterChange(1, 6, 8)));
    }

    @Test public void shortSpanHasItsOwnSequentialClock() {
        for (int actual : new int[] {2, 3, 5, 7, 9}) {
            int beam = actual < 5 ? 1 : actual < 9 ? 2 : 3;
            var notes = new ArrayList<ScoreNoteEvent>();
            for (int i = 0; i < actual; i++) {
                var n = note(i, (i + .2f) / actual, beam, false);
                notes.add(actual == 2 ? n : n.withTupletRatio(actual, 1 << beam));
            }
            var score = page(1, notes);
            float[] beats = {3, 3, 3};
            assertFalse(PrintedCadenceDurations.apply(score, beats)[2]);
            assertArrayEquals(new float[] {3, 3, 1}, beats, 0);
            try (var timing = ScoreNoteTiming.beginTimingSession(score)) {
                for (int i = 0; i < actual; i++)
                    assertEquals((double) i / actual,
                            ScoreNoteTiming.beatInMeasure(notes.get(i), score.notes(), beats[2]), .0001);
            }
        }
    }

    private static ScoreNoteEvent voice(float at, int step, int lane, int flags, float duration) {
        return new ScoreNoteEvent(2, at, step, lane, 2, .2f + .35f * lane, false, 0, flags,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration);
    }

    @Test public void mixedColumnsAndAHeldBassUseTheOrdinaryClock() {
        var notes = List.of(voice(.08f, 2, 0, 0, 1), voice(.08f, 4, 0, 0, 1),
                voice(.08f, 1, 1, 0, 2), voice(.55f, 3, 0, 1, 0), voice(.77f, 5, 0, 1, 0));
        var score = page(2, notes);
        float[] beats = {3, 3, 3};
        assertFalse(PrintedCadenceDurations.apply(score, beats)[2]);
        assertEquals(2, beats[2], 0);
        try (var timing = ScoreNoteTiming.beginTimingSession(score)) {
            double[] onsets = {0, 0, 0, 1, 1.5};
            for (int i = 0; i < notes.size(); i++)
                assertEquals(onsets[i], ScoreNoteTiming.beatInMeasure(notes.get(i), notes, beats[2]), .0001);
        }
    }

    @Test public void incompleteOrOverlappingVoicesDoNotProveDistinctAttacks() {
        var a = voice(.08f, 2, 0, 0, 1);
        var b = voice(.55f, 5, 0, 0, 1);
        var bass = voice(.08f, 1, 1, 0, 2);
        for (var lane : List.of(List.of(a, b), List.of(a, b, voice(.08f, 1, 1, 0, 1)),
                List.of(a, b, voice(.55f, 1, 1, 0, 2)),
                List.of(a, b.withPositionInMeasure(.11f), bass),
                List.of(a, a, b, bass), List.of(a, voice(.08f, 4, 0, 0, 2), b, bass),
                List.of(a.withStemDirection(1), voice(.08f, 4, 0, 0, 1).withStemDirection(-1), b, bass))) {
            assertTrue(PrintedCadenceDurations.apply(page(2, lane), new float[] {3, 3, 3})[2]);
        }
    }

    @Test public void chordTiedOrIncompleteEvidenceKeepsTheProvedAttack() {
        var first = note(0, .1f, 1, false);
        for (var other : List.of(note(1, .1f, 1, false), note(1, .11f, 1, false),
                note(1, .6f, 1, true), note(1, .6f, 2, false))) {
            var score = page(1, List.of(first, other));
            assertTrue(PrintedCadenceDurations.apply(score, new float[] {3, 3, 3})[2]);
        }
        var row = List.of(first, note(1, .6f, 1, false));
        assertTrue(PrintedCadenceDurations.apply(page(2, row), new float[] {3, 3, 3})[2]);
        assertFalse(PrintedCadenceDurations.apply(page(1, row), new float[] {3, 3, 1})[2]);
    }
}
