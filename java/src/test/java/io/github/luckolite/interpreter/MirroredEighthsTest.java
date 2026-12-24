// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import org.junit.Test;
import static org.junit.Assert.*;

public class MirroredEighthsTest {
    private static ScoreNoteEvent note(int staff, float x, int step, int stem, int beams, int dots) {
        return new ScoreNoteEvent(0, x, step, staff, 2, staff == 0 ? .25f : .75f, false, dots,
                beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(stem);
    }

    @Test public void displacedSecondNeedsCompleteBassAndIndependentChordAttacks() {
        for (int control = 0; control <= 4; control++) {
            var notes = new ArrayList<ScoreNoteEvent>();
            notes.add(note(0, .09f, 2, 1, 0, 1));
            notes.add(note(0, .09f, 5, 1, 0, 1));
            for (int i = 0; i < 6; i++) {
                float x = .09f + .15f * i;
                if (!(control == 1 && i == 2)) notes.add(note(1, x, 5 - i, 1, 1, 0));
                if (i < 3) continue;
                notes.add(note(0, x, 5, 1, 1, 0));
                notes.add(note(0, x, 2, control == 2 ? -1 : 0, i == 4 ? 2 : 1, control == 4 ? 1 : 0));
            }
            var displaced = note(0, .91f, control == 3 ? 1 : 4, 0, 2, 0);
            notes.add(displaced);
            var plan = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            PairedChordSequence.place(notes, plan, 3);
            if (control == 0) {
                assertEquals(7, plan.size());
                assertEquals(2.5, plan.get(displaced).onset(), .0001);
                for (var entry : plan.values()) assertEquals(.5, entry.duration(), .0001);
            } else assertTrue(plan.isEmpty());
        }
    }
}
