// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class RepeatedStaffBeamsTest {
    private static void bar(List<ScoreNoteEvent> notes, int measure, String rhythm) {
        for (int i = 0; i < rhythm.length(); i++) {
            float x = .08f + i * .12f + measure * .01f;
            int beam = rhythm.charAt(i) - '0';
            notes.add(new ScoreNoteEvent(measure, x, i, 0, 2, .28f, false, 0, beam));
            notes.add(new ScoreNoteEvent(measure, x + .002f, i + 3, 0, 2, .23f, false, 0, beam));
            notes.add(new ScoreNoteEvent(measure, x, 2, 1, 2, .65f, false, 0, i < 4 ? 2 : 1));
        }
    }

    @Test public void restoresBothChordMembersAndPreservesTheirCoordinates() {
        var notes = new ArrayList<ScoreNoteEvent>();
        bar(notes, 0, "11221111");
        bar(notes, 1, "22221111");
        var fixed = RepeatedStaffBeams.restore(notes, List.of());
        for (int i = 0; i < notes.size(); i++) {
            var original = notes.get(i);
            if (i < 6 && original.staffIndex() == 0) assertEquals(original.withBeamCount(2), fixed.get(i));
            else assertSame(original, fixed.get(i));
        }
        assertSame(fixed, RepeatedStaffBeams.restore(fixed, List.of()));
    }

    @Test public void preservesBalancedVariationAndConflictingWitnesses() {
        var notes = new ArrayList<ScoreNoteEvent>();
        bar(notes, 0, "22221111");
        bar(notes, 1, "11222211");
        assertSame(notes, RepeatedStaffBeams.restore(notes, List.of()));
        bar(notes, 2, "11221111");
        assertSame(notes, RepeatedStaffBeams.restore(notes, List.of()));
    }

    @Test public void requiresSameMelodyAndAlignedAccompaniment() {
        for (int index : new int[] {0, 2}) {
            var notes = new ArrayList<ScoreNoteEvent>();
            bar(notes, 0, "11221111");
            bar(notes, 1, "22221111");
            var n = notes.get(index);
            notes.set(index, new ScoreNoteEvent(0, n.positionInMeasure(), n.staffStep() + 1,
                    n.staffIndex(), 2, n.pageY(), false, 0, index == 2 ? 1 : n.beamCount()));
            assertSame(notes, RepeatedStaffBeams.restore(notes, List.of()));
        }
    }
}

