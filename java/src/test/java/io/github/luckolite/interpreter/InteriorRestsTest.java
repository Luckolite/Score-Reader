// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class InteriorRestsTest {
    private static ScoreNoteEvent note(float x, int step, int stem, int beams) {
        return new ScoreNoteEvent(0, x, step, 0, 2, .25f, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(stem);
    }

    private static IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement> resolve(
            List<ScoreNoteEvent> row, float rest) {
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        var silence = List.of(new ScoreRestEvent(0, rest, .25f, .05f, 0, 2, .5),
                new ScoreRestEvent(0, .60f, .25f, .05f, 0, 2, .5));
        RestClosedPulses.separatedChords(row, silence, 2, out);
        return out;
    }

    @Test public void movingVoiceHoldsOverLastChord() {
        var row = new ArrayList<ScoreNoteEvent>();
        row.add(note(.1f, 0, -1, 1).withFollowingRest(.5f));
        row.add(note(.1f, 3, -1, 1).withFollowingRest(.5f));
        row.add(note(.1f, 5, 1, 1));
        row.add(note(.3f, 6, 1, 2));
        row.add(note(.45f, 8, 1, 2));
        row.add(note(.6f, 7, 1, 1));
        row.add(note(.8f, 1, -1, 1));
        row.add(note(.8f, 4, -1, 1));
        var out = resolve(row, .30f);
        assertEquals(.5, out.get(row.get(0)).duration(), 0);
        assertEquals(1, out.get(row.get(5)).duration(), 0);
        assertTrue(resolve(row, .4f).isEmpty());
        row.set(7, note(.8f, 4, 1, 1));
        assertTrue(resolve(row, .3f).isEmpty());
    }

    @Test public void clearRestGapBoundsAnOpeningDyad() {
        var row = List.of(note(.1f, 1, 0, 0).withFollowingRest(1),
                note(.1f, 4, 0, 1).withFollowingRest(1), note(.75f, 5, 1, 2), note(.88f, 7, 1, 2));
        assertEquals(.5, resolve(row, .34f).get(row.get(0)).duration(), 0);
    }
}
