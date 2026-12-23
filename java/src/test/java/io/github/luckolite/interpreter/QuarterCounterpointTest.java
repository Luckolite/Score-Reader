// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import org.junit.Test;
import static org.junit.Assert.*;

public final class QuarterCounterpointTest {
    private static ScoreNoteEvent note(float x, int hand, int stem, int beats) {
        return new ScoreNoteEvent(1, x, 2 + stem, hand, 2, hand == 0 ? .3f : .7f,
                false, 0, beats == 0 ? 1 : 0, 2, beats).withStemDirection(stem);
    }

    @Test public void alternatingEighthsDoNotShortenTheTwoQuarterLines() {
        for (int hand = 0; hand < 2; hand++) {
            var row = new ArrayList<ScoreNoteEvent>();
            var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            for (int beat = 0; beat < 4; beat++) {
                float x = .06f + .24f * beat;
                row.add(note(x, hand, -1, 0));
                row.add(note(x + .12f, hand, -1, 0));
                row.add(note(x, hand, 1, beat == 1 ? 0 : 1));
                row.add(note(x, 1 - hand, -1, beat == 2 ? 0 : 1));
            }
            var sustained = note(.3f, 1 - hand, 1, 2);
            row.add(sustained);
            PairedChordSequence.place(row, out, 4);
            assertEquals(16, out.size());
            assertNull(out.get(sustained));
            assertEquals(1, out.get(row.get(6)).duration(), 0);
            assertEquals(1, out.get(row.get(11)).duration(), 0);
            assertEquals(2.5, out.get(row.get(9)).onset(), 0);
            out.clear();
            var mark = row.get(6).withArticulations(NoteOrnament.withTremolo(0, 2));
            row.set(6, mark);
            PairedChordSequence.place(row, out, 4);
            assertNull(out.get(mark));
            assertEquals(1, out.get(row.get(11)).duration(), 0);
            out.clear();
            row.set(9, row.get(9).withStemDirection(1));
            PairedChordSequence.place(row, out, 4);
            assertTrue(out.isEmpty());
            row.remove(9);
            PairedChordSequence.place(row, out, 4);
            assertTrue(out.isEmpty());
        }
    }
}
