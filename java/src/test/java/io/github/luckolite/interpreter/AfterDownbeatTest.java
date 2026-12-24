// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class AfterDownbeatTest {
    private static ScoreNoteEvent note(int hand, float x, int stem, int beats, int dots) {
        return new ScoreNoteEvent(0, x, stem * 3, hand, 2, .25f + hand * .4f, false, dots,
                beats == 0 ? 1 : 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beats).withStemDirection(stem);
    }

    private static IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement> resolve(
            List<ScoreNoteEvent> row, boolean paired) {
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        var rests = new ArrayList<ScoreRestEvent>();
        rests.add(new ScoreRestEvent(0, .12f, .3f, .05f, 0, 2, .5));
        if (paired) rests.add(new ScoreRestEvent(0, .12f, .7f, .05f, 1, 2, .5));
        RestClosedPulses.separatedChords(row, rests, 2, out);
        return out;
    }

    @Test public void keepTheLastEighthWhenMovingOntoTheLowerStaff() {
        var row = List.of(note(1, .12f, -1, 2, 0), note(0, .34f, 1, 0, 0),
                note(0, .56f, 1, 0, 0), note(1, .78f, 1, 0, 0));
        assertEquals(1.5, resolve(row, false).get(row.get(3)).onset(), 0);
    }

    @Test public void sustainAgainstTwoFurtherAttacksRequiresTwoRests() {
        var row = List.of(note(1, .12f, -1, 2, 0), note(0, .34f, 1, 1, 1),
                note(0, .34f, -1, 1, 1), note(1, .34f, 1, 1, 1),
                note(0, .56f, -1, 0, 0), note(0, .78f, -1, 0, 0));
        assertEquals(1.5, resolve(row, true).get(row.get(1)).duration(), 0);
        assertEquals(.5, resolve(row, true).get(row.get(2)).duration(), 0);
        assertTrue(resolve(row, false).isEmpty());
    }
}
