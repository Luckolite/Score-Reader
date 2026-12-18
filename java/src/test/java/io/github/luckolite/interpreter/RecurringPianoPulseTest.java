// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class RecurringPianoPulseTest {
    private final Map<Integer, List<ScoreNoteEvent>> rows = new HashMap<>();
    private final Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> slots = new IdentityHashMap<>();

    private ScoreNoteEvent attack(int bar, int column, int count, int hand, int beams, int step) {
        float x = (column + .5f) / count;
        var n = new ScoreNoteEvent(bar, x, step, hand, 2, hand == 0 ? .3f : .7f, false, 0,
                beams, 0, beams == 0 ? 1 : 0, 1, 0, 0, hand == 0 ? 30 : 18, false,
                0, false, 0, 0, 1, 1, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
        rows.computeIfAbsent(bar, k -> new ArrayList<>()).add(n);
        return n;
    }

    @Test public void usesBothStaffsToRecoverThreeAttacksPerBeat() {
        for (int b = 0; b < 2; b++)
            for (int i = 0; i < 9; i++) attack(b, i, 9, i % 3 == 0 ? 1 : 0, 1, i);
        RecurringPianoPulse.place(rows, Map.of(), slots, true);
        assertTrue(slots.isEmpty());
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertEquals(18, slots.size());
        assertEquals(new GrandStaffPulseClock.Placement(2, .5, 3), slots.get(rows.get(0).get(6)));
        assertEquals(new GrandStaffPulseClock.Placement(8.0 / 3, 1.0 / 3, 3), slots.get(rows.get(1).get(8)));
    }

    @Test public void quarterChordCanPrecedeOrFollowTwoTripletGroups() {
        for (int b = 0; b < 2; b++) {
            int chord = b == 0 ? 0 : 6;
            for (int i = 0; i < 7; i++) attack(b, i, 7, 0, i == chord ? 0 : 1, i);
            attack(b, chord, 7, 0, 0, 9);
            attack(b, 0, 7, 1, 0, 1);
            attack(b, b == 0 ? 4 : 6, 7, 1, 0, 5);
        }
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertEquals(1, slots.get(rows.get(0).get(1)).onset(), 0);
        assertEquals(2, slots.get(rows.get(1).get(6)).onset(), 0);
        assertEquals(1, slots.get(rows.get(1).get(6)).duration(), 0);
    }

    private void accompaniment(int bar, int count, boolean complete) {
        if (complete) attack(bar, 0, count, 1, 0, -1);
        for (int i = 1; i < count; i++)
            for (int step : new int[]{3, 6}) attack(bar, i, count, 1, count == 3 ? 0 : 1, step);
        if (count == 3) attack(bar, 0, count, 0, 0, 6);
    }

    @Test public void missingBassDoesNotCreateANoteOrShiftAnsweringChords() {
        accompaniment(0, 4, true);
        accompaniment(1, 4, false);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertEquals(6, slots.size());
        assertEquals(new GrandStaffPulseClock.Placement(.5, .5, 2), slots.get(rows.get(1).get(0)));
        assertEquals(6, rows.get(1).size());
    }

    @Test public void waltzNeedsRecurrenceAndNoConflictingBassRest() {
        accompaniment(0, 3, true);
        accompaniment(1, 3, true);
        RecurringPianoPulse.place(rows, Map.of(1, List.of(new ScoreRestEvent(1, .5f, .7f, .1f, 1, 2, .5))), slots, false);
        assertTrue(slots.isEmpty());
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertEquals(10, slots.size());
        assertEquals(new GrandStaffPulseClock.Placement(2, 1, 3), slots.get(rows.get(1).get(3)));
    }

    @Test public void repeatedSixteenthsRetainPriorPlacements() {
        for (int b = 0; b < 2; b++)
            for (int i = 0; i < 8; i++) attack(b, i, 8, 1, i % 4 == 1 ? 1 : 2, i % 2);
        var existing = new GrandStaffPulseClock.Placement(0, .5, 2);
        slots.put(rows.get(0).get(0), existing);
        RecurringPianoPulse.place(rows, Map.of(), slots, false);
        assertSame(existing, slots.get(rows.get(0).get(0)));
        assertEquals(new GrandStaffPulseClock.Placement(1.75, .25, 2), slots.get(rows.get(1).get(7)));
    }
}
