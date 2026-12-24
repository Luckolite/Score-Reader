// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PartialEndingTest {
    private static ScoreNoteEvent note(float x, int hand, int stem, int beams, int beats) {
        return new ScoreNoteEvent(1, x, 2 + stem, hand, 2, hand == 0 ? .3f : .7f,
                false, 0, beams, 2, beats).withStemDirection(stem);
    }

    @Test public void independentBeamRunEndsWithTheOtherHand() {
        for (int hand = 0; hand < 2; hand++) {
            var row = new ArrayList<ScoreNoteEvent>();
            row.add(note(.1f, hand, -1, 0, 2));
            row.add(note(.1f, 1 - hand, -1, 0, 1));
            var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            float x = .1f;
            for (int beams : new int[]{1, 1, 2, 2, 1}) {
                row.add(note(x, 1 - hand, 1, beams, 0));
                x += .45f / (1 << beams);
            }
            GrandStaffPulseClock.partialEnding(row, 3, out);
            assertEquals(5, out.size());
            assertEquals(1.25, out.get(row.get(5)).onset(), 0);
            assertEquals(.25, out.get(row.get(5)).duration(), 0);
            assertEquals(1.5, out.get(row.get(6)).onset(), 0);
            out.clear();
            var other = note(.57f, 1 - hand, 0, 1, 0);
            row.add(other);
            GrandStaffPulseClock.partialEnding(row, 4, out);
            assertEquals(1, out.get(other).onset(), 0);
            out.clear();
            row.set(7, note(.45f, 1 - hand, 0, 1, 0));
            GrandStaffPulseClock.partialEnding(row, 4, out);
            assertTrue(out.isEmpty());
            row.remove(7);
            row.remove(5);
            GrandStaffPulseClock.partialEnding(row, 4, out);
            assertTrue(out.isEmpty());
        }
    }
}
