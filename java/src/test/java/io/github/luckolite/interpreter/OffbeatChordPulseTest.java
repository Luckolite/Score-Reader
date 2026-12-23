// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class OffbeatChordPulseTest {
    private static ScoreNoteEvent note(float x, int hand, int step, boolean melody, boolean dotted) {
        return new ScoreNoteEvent(0, x, step, hand, 2, hand == 0 ? .3f : .7f, false,
                dotted ? 1 : 0, melody ? 0 : 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, melody ? 1 : 0)
                .withStemDirection(melody ? 1 : -1);
    }

    private static List<ScoreNoteEvent> row(boolean dotted) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (float x : new float[] {.1f, .55f}) {
            notes.add(note(x, 0, 7, true, dotted && notes.isEmpty()));
            notes.add(note(x, 1, 1, false, false));
            notes.add(note(x + .3f, 1, 5, false, false));
            notes.add(note(x + .3f, 0, 0, false, false));
            notes.add(note(x + .3f, 0, 2, false, false));
        }
        return notes;
    }

    private static List<ScoreRestEvent> rests(float firstBass) {
        return List.of(new ScoreRestEvent(0, .1f, .3f, .04f, 0, 2, 1),
                new ScoreRestEvent(0, firstBass, .7f, .04f, 1, 2, .5),
                new ScoreRestEvent(0, .7f, .7f, .04f, 1, 2, .5));
    }

    @Test public void repeatedChordsAndMiddleRestsRecoverBothPulses() {
        var notes = row(true);
        var result = OffbeatChordPulse.resolve(notes, rests(.25f));
        assertEquals(10, result.size());
        assertEquals(1.5, result.get(notes.get(5)).duration(), 0);
        assertEquals(1, result.get(notes.get(3)).onset(), 0);
        assertEquals(2.5, result.get(notes.get(9)).onset(), 0);
    }

    @Test public void requireBothBassRestsAndADottedAnchor() {
        assertNull(OffbeatChordPulse.resolve(row(false), rests(.25f)));
        assertNull(OffbeatChordPulse.resolve(row(true), rests(.4f)));
        assertNull(OffbeatChordPulse.resolve(row(true), rests(.7f)));
    }

    @Test public void doNotStretchMovingVoice() {
        var notes = row(true);
        notes.add(note(.25f, 0, 5, false, false));
        assertNull(OffbeatChordPulse.resolve(notes, rests(.25f)));
    }
}
