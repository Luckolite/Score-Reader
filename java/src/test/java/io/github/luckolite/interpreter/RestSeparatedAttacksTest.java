// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class RestSeparatedAttacksTest {
    private static ScoreNoteEvent note(float x, int hand, int depth) {
        return new ScoreNoteEvent(0, x, 2, hand, 2, .2f + hand*.5f, false, 0, depth,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, depth == 0 ? 1 : 0);
    }

    private static ScoreRestEvent rest(float x, double beats) {
        return new ScoreRestEvent(0, x, .2f, .02f, 0, 2, beats);
    }

    @Test public void completeRestTailRecoversShortFlagWithoutInventingAnUpbeat() {
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        var n = note(.15f, 0, 2);
        var rests = List.of(rest(.26f, .125), rest(.35f, .25), rest(.47f, .5), rest(.7f, 1));
        assertFalse(RestSeparatedAttacks.place(List.of(n.withLeadingRest(.25f)), rests, 2, out));
        assertFalse(RestSeparatedAttacks.place(List.of(n), rests, 3, out));
        assertFalse(RestSeparatedAttacks.place(List.of(n), rests.subList(0, 3), 2, out));
        assertTrue(out.isEmpty());
        assertTrue(RestSeparatedAttacks.place(List.of(n), rests, 2, out));
        assertEquals(0, out.get(n).onset(), 0);
        assertEquals(.125, out.get(n).duration(), 0);
    }

    @Test public void missingRestTailsNeedBothSpacingAndMeterAgreement() {
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        var lead = note(.06f, 0, 2);
        var end = note(.77f, 0, 2);
        var rests = List.of(rest(.14f, .25), rest(.22f, .5), rest(.35f, .25),
                rest(.59f, .25), rest(.66f, .25), rest(.84f, .25), rest(.91f, .5));
        assertFalse(RestSeparatedAttacks.place(List.of(lead, note(.39f, 0, 2), end), rests, 4, out));
        assertTrue(out.isEmpty());
        var middle = note(.51f, 0, 2);
        assertTrue(RestSeparatedAttacks.place(List.of(lead, middle, end), rests, 4, out));
        assertEquals(2, out.get(middle).onset(), 0);
        assertEquals(3, out.get(end).onset(), 0);
    }

    @Test public void regularSpacingRequiresRepeatedIndependentRests() {
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        var row = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < 6; i++) {
            row.add(note((i+.2f)/6, 0, 1));
            if (i%2 == 0) rests.add(rest((i+.7f)/6, .25));
        }
        assertFalse(RestSeparatedAttacks.place(row, rests.subList(0, 2), 3, out));
        assertTrue(RestSeparatedAttacks.place(row, rests, 3, out));
        assertEquals(.25, out.get(row.get(5)).duration(), 0);
        assertEquals(2.5, out.get(row.get(5)).onset(), 0);
    }

    @Test public void alignedClosingTripletUsesTheRestingHandsPrintedSubdivision() {
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < 4; i++) {
            notes.add(note(i == 0 ? .05f : .19f*i, 1, i == 0 ? 0 : 1));
            if (i > 0) rests.add(new ScoreRestEvent(0, .19f*i+.08f, .7f, .02f, 1, 2, i == 3 ? .25 : .5));
        }
        for (int i = 0; i < 3; i++) {
            float x = .75f+i*.1f;
            notes.add(note(x, 0, 3).withTupletRatio(3, 2).withLeadingRest(i == 0 ? 3.75f : 0));
            notes.add(note(x, 1, i == 1 ? 2 : 3));
        }
        var last = notes.set(9, note(.9f, 1, 3));
        assertFalse(RestSeparatedAttacks.place(notes, rests, 4, out));
        assertTrue(out.isEmpty());
        notes.set(9, last);
        assertTrue(RestSeparatedAttacks.place(notes, rests, 4, out));
        assertEquals(3, out.get(notes.get(3)).onset(), 0);
        assertEquals(4-1./12, out.get(last).onset(), 1e-8);
        assertEquals(out.get(notes.get(8)), out.get(last));
    }
}
