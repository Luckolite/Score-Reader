// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class AlternatingChordsTest {
    private static ScoreNoteEvent note(float x, int pitch, int flags) {
        return new ScoreNoteEvent(0, x, pitch, 0, 2, .25f, false, 0, flags,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, flags == 0 ? 1 : 0).withStemDirection(1);
    }

    private static List<ScoreNoteEvent> line(int openingFlags) {
        return List.of(note(.07f, 0, openingFlags), note(.07f, 2, 0), note(.07f, 5, 1),
                note(.31f, 5, 1).withFollowingRest(.5f), note(.56f, 2, 0),
                note(.56f, 5, 1), note(.8f, 1, 1));
    }

    private static IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement> resolve(
            List<ScoreNoteEvent> notes, float restX) {
        var result = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        var rests = List.of(new ScoreRestEvent(0, restX, .25f, .04f, 0, 2, .5),
                new ScoreRestEvent(0, .92f, .7f, .04f, 1, 2, .5));
        RestClosedPulses.separatedChords(notes, rests, 4, result);
        return result;
    }

    @Test public void restsAndQuarterMajoritiesAgree() {
        var row = line(0);
        var result = resolve(row, .44f);
        assertEquals(row.size(), result.size());
        assertEquals(1, result.get(row.get(3)).onset(), 0);
        assertEquals(1, result.get(row.get(5)).duration(), 0);
        assertEquals(3, result.get(row.get(6)).onset(), 0);
    }

    @Test public void tiedEighthMustMatchOneQuarterBeforePrintedRest() {
        var row = new java.util.ArrayList<>(line(0));
        var target = row.get(3).withStaffStep(2).withIncomingTie(ScoreNoteEvent.ACCIDENTAL_FROM_KEY);
        row.set(3, target);
        assertEquals(1, resolve(row, .44f).get(target).onset(), 0);
        row.set(3, target.withStaffStep(5));
        assertTrue(resolve(row, .44f).isEmpty());
        row.set(3, target.withWrittenAccidental(1));
        assertTrue(resolve(row, .44f).isEmpty());
    }

    @Test public void preserveConflictingPulses() {
        assertTrue(resolve(line(1), .44f).isEmpty());
        assertTrue(resolve(line(0), .51f).isEmpty());
    }
}
