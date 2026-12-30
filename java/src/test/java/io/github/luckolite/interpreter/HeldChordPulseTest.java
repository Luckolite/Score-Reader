// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class HeldChordPulseTest {
    private static ScoreNoteEvent note(int staff, int step, float x, boolean hold) {
        return new ScoreNoteEvent(0, x, step, staff, 3, .2f + staff * .25f - .01f * step,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, hold ? 4 : 1)
                .withStemDirection(hold ? 0 : -1);
    }

    private static ArrayList<ScoreNoteEvent> notes() {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(0, 4, .115f, true));
        notes.add(note(1, 5, .12f, true));
        for (int i = 0; i < 4; i++) {
            notes.add(note(1, 1, .23f + .19f * i, false));
            notes.add(note(1, 3, .23f + .19f * i, false));
        }
        return notes;
    }

    private static ScorePageInterpretation page(List<ScoreNoteEvent> notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f,.9f,.1f,.9f)),
                notes, 0, List.of(), List.of(), List.of(new ScoreMeterChange(0, 2, 2)), List.of());
    }

    @Test public void movingChordsStartAlongsideIndependentWholeNote() {
        var notes = notes();
        var score = page(notes);
        var clock = GrandStaffPulseClock.resolve(score);
        assertEquals(9, clock.size());
        try (var session = ScoreNoteTiming.beginTimingSession(score)) {
            for (int i = 2; i < notes.size(); i++) {
                var n = notes.get(i);
                assertEquals((i - 2) / 2, ScoreNoteTiming.beatInMeasure(n, notes, 4), .0001);
                assertEquals(1, ScoreNoteTiming.resolvedWrittenDurationBeats(n, notes, 4), .0001);
            }
            assertEquals(4, clock.get(notes.get(1)).duration(), .0001);
        }
    }

    @Test public void ambiguousStaffOrIncompleteLineCannotEstablishTheDownbeat() {
        for (int remove : new int[]{0, 1, 3}) {
            var notes = notes();
            notes.remove(remove);
            assertTrue(GrandStaffPulseClock.resolve(page(notes)).isEmpty());
        }
        var notes = notes();
        notes.set(0, note(0, 3, .29f, true));
        assertTrue(GrandStaffPulseClock.resolve(page(notes)).isEmpty());
    }
}
