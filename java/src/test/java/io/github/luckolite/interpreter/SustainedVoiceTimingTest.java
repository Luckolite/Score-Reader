// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.*;
import org.junit.Test;

public final class SustainedVoiceTimingTest {
    private static ScoreNoteEvent note(float x, int staff, int step, int stem, int length) {
        return new ScoreNoteEvent(0, x, step, staff, 2, staff == 0 ? .3f : .7f, false, 0,
                0, 2, length, 1, 0, 0, staff == 0 ? 30 : 18, false,
                0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static List<ScoreNoteEvent> voices(int staff, float sustain, float middle, int length) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(sustain, staff, 3, 0, 4));
        int stem = staff == 0 ? 1 : -1;
        for (int step : new int[]{0, 7}) {
            notes.add(note(.17f, staff, step, stem, 1));
            notes.add(note(middle, staff, step + 1, stem, length));
            notes.add(note(.82f, staff, step + 2, stem, 1));
        }
        notes.add(note(.16f, 1 - staff, 6, 0, 4));
        return notes;
    }

    private static ScorePageInterpretation score(List<ScoreNoteEvent> notes, ScoreRestEvent... rests) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .1f, .9f)),
                notes, 1, List.of(), List.of(), List.of(), List.of(rests));
    }

    @Test public void openingWholeNoteMayBeDisplacedToEitherSideInEitherHand() {
        for (int staff : new int[]{0, 1}) for (float x : new float[]{.13f, .21f}) {
            var notes = voices(staff, x, .41f, 2);
            var page = score(notes);
            var placements = GrandStaffPulseClock.resolve(page);
            assertEquals(7, placements.size());
            double[] starts = {0, 0, 1, 3, 0, 1, 3};
            try (var session = ScoreNoteTiming.beginTimingSession(page)) {
                for (int i = 0; i < starts.length; i++) {
                    var n = notes.get(i);
                    assertEquals(starts[i], ScoreNoteTiming.beatInMeasure(n, notes, 4), 0);
                    assertEquals(n.unbeamedDurationBeats(),
                            ScoreNoteTiming.resolvedWrittenDurationBeats(n, notes, 4), 0);
                }
            }
        }
    }

    @Test public void delayOrIncompleteVoiceKeepsItsPrintedGap() {
        assertTrue(GrandStaffPulseClock.resolve(score(voices(0, .02f, .41f, 2))).isEmpty());
        assertTrue(GrandStaffPulseClock.resolve(score(voices(0, .13f, .41f, 1))).isEmpty());
        assertTrue(GrandStaffPulseClock.resolve(score(voices(0, .13f, .25f, 2))).isEmpty());
        var notes = voices(0, .13f, .41f, 2);
        assertTrue(GrandStaffPulseClock.resolve(score(notes,
                new ScoreRestEvent(0, .08f, .3f, .02f, 0, 2))).isEmpty());
        notes.set(4, note(.17f, 0, 7, 1, 2));
        assertTrue(GrandStaffPulseClock.resolve(score(notes)).isEmpty());
    }

    @Test public void overhangCannotConsumeTheLastAttack() {
        double[] impossible = { .5, .5, .5, .5, .5 };
        assertTrue(ScoreRhythmGeometry.overfillsMeasure(impossible, 2, true));
        assertFalse(ScoreRhythmGeometry.overfillsMeasure(impossible, 2, false));
        assertTrue(ScoreRhythmGeometry.fillsMeasure(impossible, 2));
        double[] sustain = { .5, .5, .5, 1 };
        assertFalse(ScoreRhythmGeometry.overfillsMeasure(sustain, 2, true));
        assertTrue(ScoreRhythmGeometry.fillsMeasure(sustain, 2));
    }

    private static ScoreNoteEvent attack(int stem, int beams, int dots) {
        return new ScoreNoteEvent(0, .1f, stem * 3, 0, 1, .4f, false, dots,
                beams, 2, beams == 0 ? 1 : 0, 1, 0, 0, 30, false,
                0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    @Test public void opposingQuarterDoesNotDotTheMovingVoice() {
        for (int stem : new int[]{1, -1}) {
            var group = new ScoreNoteTiming.RhythmGroup(.1f);
            group.add(attack(stem, 0, 1));
            group.add(attack(-stem, 1, 0));
            assertEquals(.5, group.writtenDuration(), 0);
            group.add(attack(-stem, 1, 1));
            assertEquals(.75, group.writtenDuration(), 0);
        }
    }

    @Test public void sameOrUncertainStemsPreserveSharedDots() {
        for (int stem : new int[]{0, 1}) {
            var group = new ScoreNoteTiming.RhythmGroup(.1f);
            group.add(attack(stem, 1, 0));
            group.add(attack(1, 0, 1));
            assertEquals(.75, group.writtenDuration(), 0);
        }
    }
}
