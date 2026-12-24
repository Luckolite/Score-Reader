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

public class ClosingVoiceSequenceTest {
    private static ScoreNoteEvent note(int staff, int sign, int step, float x, double length) {
        return new ScoreNoteEvent(0, x, step, staff, 2, .25f + .45f * staff, false,
                0, length == .5 ? 1 : 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                length == .5 ? 0 : (float) length).withStemDirection(sign);
    }

    private static Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> placements(List<ScoreNoteEvent> row) {
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        RecurringPianoPulse.place(Map.of(0, row), Map.of(), out, false);
        return out;
    }

    private static List<ScoreNoteEvent> held(float x, int hand) {
        var row = new ArrayList<ScoreNoteEvent>();
        row.add(note(hand, -1, 1, .36f, 1));
        row.add(note(hand, -1, 3, .55f, 1));
        row.add(note(hand, -1, 4, .76f, .5));
        row.add(note(hand, -1, 2, .89f, .5));
        row.add(note(1 - hand, 1, 2, x, 2));
        row.add(note(1 - hand, 1, 5, x, 2));
        return row;
    }

    @Test public void alignedHalfNoteProvesDelayedEntryOnEitherStaff() {
        for (int hand = 0; hand < 2; hand++) {
            var row = held(.56f, hand);
            var out = placements(row);
            assertEquals(1, out.get(row.get(0)).onset(), 0);
            assertEquals(3.5, out.get(row.get(3)).onset(), 0);
            assertEquals(2, out.get(row.get(4)).onset(), 0);
        }
    }

    @Test public void interleavedDirectionsKeepTheirPulseAcrossAStaffChange() {
        var row = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 7; i++) {
            int stem = i % 2 == 0 ? 1 : -1;
            row.add(note(i < 3 && stem == 1 ? 0 : 1, stem, i, .26f + i * .11f, i == 6 ? .5 : 1));
        }
        row.add(note(0, 0, 5, .26f, 1));
        var out = placements(row);
        for (int i = 0; i < 7; i++) assertEquals((i + 1) * .5, out.get(row.get(i)).onset(), 0);
        assertEquals(.5, out.get(row.get(7)).onset(), 0);
    }

    @Test public void unalignedSustainOrTupletCannotEstablishStraightEndings() {
        var shifted = held(.63f, 0);
        assertFalse(placements(shifted).containsKey(shifted.get(0)));
        var thirds = held(.55f, 1);
        thirds.set(2, thirds.get(2).withTupletRatio(3, 2));
        assertFalse(placements(thirds).containsKey(thirds.get(0)));
    }
}
