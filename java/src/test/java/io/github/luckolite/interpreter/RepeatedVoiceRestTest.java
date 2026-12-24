// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class RepeatedVoiceRestTest {
    private static ScoreNoteEvent note(float x, int stem, int step, int beams) {
        return new ScoreNoteEvent(0, x, step, 0, 2, .3f, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> voices(int pedal, boolean shared) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 5; i++) {
            float x = .18f + .16f * i;
            notes.add(note(x, pedal, 4 * pedal, i == 3 ? 2 : 1));
            if (i == 0) continue;
            notes.add(note(x, -pedal, -4 * pedal, i == 3 && shared ? 2 : 1));
            if (i == 3 && shared) notes.add(note(x + .08f, -pedal, -5 * pedal, 2));
        }
        return notes;
    }

    private static List<ScoreRestEvent> rests() {
        return List.of(new ScoreRestEvent(0, .04f, .2f, .05f, 0, 2, 1),
                new ScoreRestEvent(0, .04f, .4f, .05f, 0, 2, .5));
    }

    @Test public void nextSoundingVoiceOwnsTheShorterOpeningRest() {
        for (int pedal : new int[]{-1, 1}) {
            var row = voices(pedal, true);
            var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            IndependentStemLines.place(row, rests(), 3, out);
            assertEquals(row.size(), out.size());
            assertEquals(.5, out.get(row.get(0)).onset(), 0);
            assertEquals(1, out.get(row.get(2)).onset(), 0);
            assertEquals(.5, out.get(row.get(5)).duration(), 0);
            assertEquals(.25, out.get(row.get(6)).duration(), 0);
        }
    }

    @Test public void isolatedShortNoteNeedsAnOpposingSixteenth() {
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        IndependentStemLines.place(voices(1, false), rests(), 3, out);
        assertTrue(out.isEmpty());
    }
}
