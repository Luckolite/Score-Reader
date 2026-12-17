// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class ParallelBeamClockTest {
    private static ScoreNoteEvent note(float x, int step, int hand, int staff, int beams) {
        return new ScoreNoteEvent(0, x, step, staff, 2, staff == 0 ? .3f : .7f, false,
                0, beams, 0, beams == 0 ? 1 : 0, 1, 0, 0, staff == 0 ? 30 : 18,
                hand != staff, 0, false, 0, 0, 1, hand == 0 ? 1 : -1,
                ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static ScorePageInterpretation page(List<ScoreNoteEvent> notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes);
    }

    @Test
    public void pairedVoicesKeepTheirPulseAcrossStaffChanges() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 8; i++) {
            float x = .08f + .12f * i;
            notes.add(note(x, 1, 1, 1, 2));
            notes.add(note(x + .028f, 5, 0, i % 4 == 1 ? 1 : 0, 2));
        }
        var score = page(notes);
        try (var timing = ScoreNoteTiming.beginTimingSession(score)) {
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                assertEquals((i / 2) * .25, ScoreNoteTiming.beatInMeasure(n, score.notes(), 2f), 0);
            }
        }
        notes.set(5, note(.415f, 5, 0, 0, 2));
        assertFalse(GrandStaffPulseClock.resolve(page(notes)).containsKey(notes.get(5)));
    }

    @Test
    public void completeChordColumnsOutvoteIsolatedFlags() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 4; i++) {
            float x = .12f + .23f * i;
            notes.add(note(x, 1, 1, 1, 0));
            notes.add(note(x + .01f, 5, 1, 1, i == 2 ? 2 : 0));
        }
        var clock = GrandStaffPulseClock.resolve(page(notes));
        for (int i = 0; i < notes.size(); i++) {
            var pulse = clock.get(notes.get(i));
            assertEquals(i / 2, pulse.onset(), 0);
            assertEquals(1, pulse.duration(), 0);
        }
        notes.set(5, note(.685f, 5, 1, 1, 2));
        assertFalse(GrandStaffPulseClock.resolve(page(notes)).containsKey(notes.get(5)));
    }
}
