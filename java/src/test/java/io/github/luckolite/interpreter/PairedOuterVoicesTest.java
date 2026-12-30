// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class PairedOuterVoicesTest {
    private static ScoreNoteEvent note(float x, int staff, int direction, int beams, int dots) {
        return new ScoreNoteEvent(0, x, direction * 3, staff, 2, staff == 0 ? .3f : .7f, false, dots,
                beams, 0, beams == 0 ? 1 : 0, 1, 0, 0, staff == 0 ? 30 : 18, false,
                0, false, 0, 0, 1, direction, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static List<ScoreNoteEvent> voices() {
        var values = new ArrayList<ScoreNoteEvent>();
        for (int staff = 0; staff < 2; staff++) {
            int stem = staff == 0 ? 1 : -1;
            values.add(note(.02f, staff, stem, 1, 1));
            values.add(note(.203f, staff, stem, 2, 0));
            values.add(note(.264f, staff, stem, 1, 1));
            values.add(note(.447f, staff, stem, 2, 0));
            values.add(note(.508f, staff, stem, 0, 0));
            values.add(note(.752f, staff, stem, 0, 0));
            for (int slot = 0; slot < 16; slot += slot % 4 < 2 ? 1 : 2) {
                int beams = slot % 4 < 2 ? 2 : 1;
                if (staff == 1 && slot == 1) beams = 1;
                values.add(note(.02f + .061f * slot, staff, -stem, beams, 0));
            }
        }
        return values;
    }

    private static IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement> plan(
            List<ScoreNoteEvent> row) throws ReflectiveOperationException {
        var method = GrandStaffPulseClock.class.getDeclaredMethod("pairedOuterVoices", List.class, java.util.Map.class);
        method.setAccessible(true);
        var result = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        method.invoke(null, row, result);
        return result;
    }

    @Test
    public void pairedAnchorsAndClearWidthsRepairOneBrokenSixteenth() throws ReflectiveOperationException {
        var row = voices();
        var result = plan(row);
        assertEquals(row.size(), result.size());
        assertEquals(.25, result.get(row.get(25)).onset(), 0);
        assertEquals(.25, result.get(row.get(25)).duration(), 0);
        assertEquals(0.75, result.get(row.get(0)).duration(), 0);
    }

    @Test
    public void missingOrMismatchedWitnessCannotSetAnyPlacement() throws ReflectiveOperationException {
        var row = voices();
        row.set(18, note(.02f, 1, -1, 0, 1));
        assertTrue(plan(row).isEmpty());
        row = voices();
        row.set(25, note(.20f, 1, 1, 2, 0));
        assertTrue(plan(row).isEmpty());
        row = voices();
        row.remove(0);
        assertTrue(plan(row).isEmpty());
    }
}
