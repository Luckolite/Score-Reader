// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class OffbeatReplyTest {
    private static ScoreNoteEvent note(int hand, float x, int step, int stem, double beats) {
        return new ScoreNoteEvent(0, x, step, hand, 2, .25f + hand * .4f, false,
                0, beats == .5 ? 1 : 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                beats == .5 ? 0 : (float) beats).withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> row(int offset) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (float x : new float[]{.16f, .63f}) {
            for (int step : new int[]{1, 4}) {
                notes.add(note(0, x, step, 1, .5));
                notes.add(note(0, x + .14f, step + 1, 1, 1));
            }
        }
        notes.add(note(1, .05f, 1, -1, .5));
        notes.add(note(1, .05f, 4, -1, .5));
        notes.add(note(1, .49f, 4, 1, 2));
        notes.add(note(1, .56f, 4 + offset, -1, 1));
        notes.add(note(1, .77f, 1, -1, 1));
        return notes;
    }

    private static Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> resolve(List<ScoreNoteEvent> notes, float x) {
        var rests = List.of(new ScoreRestEvent(0, .16f, .7f, .05f, 1, 2, .5),
                new ScoreRestEvent(0, x, .7f, .05f, 1, 2, 1));
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        RecurringPianoPulse.place(Map.of(0, notes), Map.of(0, rests), out, false);
        return out;
    }

    @Test public void displacedUnisonSupportsRepeatedOffbeatReplies() {
        var notes = row(0);
        var out = resolve(notes, .30f);
        assertEquals(.5, out.get(notes.get(0)).onset(), 0);
        assertEquals(2.5, out.get(notes.get(4)).onset(), 0);
        assertEquals(2, out.get(notes.get(10)).onset(), 0);
        assertEquals(2, out.get(notes.get(11)).onset(), 0);
        assertEquals(2, out.get(notes.get(10)).duration(), 0);
        assertEquals(1, out.get(notes.get(11)).duration(), 0);
    }

    @Test public void unrelatedPitchOrMisalignedRestVetoes() {
        var same = row(0);
        var different = row(1);
        assertFalse(resolve(same, .42f).containsKey(same.get(0)));
        assertFalse(resolve(different, .30f).containsKey(different.get(0)));
    }
}
