// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class SplitQuarterTest {
    private static ScoreNoteEvent note(int staff, float x, int step, int stem, double length) {
        return new ScoreNoteEvent(2, x, step, staff, 2, staff == 0 ? .3f : .7f,
                false, length == 1.5 ? 1 : 0, length == .5 ? 1 : 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                1f).withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> phrase(int split, float x, double anchor) {
        return List.of(note(0, .10f, 3, 1, 1), note(0, .10f, 4, -1, 1),
                note(0, .38f, 5, 1, .5), note(0, .53f, 2, 1, 1),
                note(0, x, split, -1, 1), note(0, x, 6, -1, 1),
                note(0, .84f, 5, -1, .5),
                note(1, .10f, 2, 1, anchor), note(1, .10f, 5, 1, anchor),
                note(1, .53f, 3, 1, 1), note(1, .53f, 7, 1, 1),
                note(1, .84f, 6, 1, .5));
    }

    @Test public void twoLinesCloseTogetherAfterAnOffsetSecond() {
        var map = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        var notes = phrase(3, .59f, 1.5);
        PairedChordSequence.place(notes, map, 3);
        assertEquals(notes.size(), map.size());
        assertEquals(1.5, map.get(notes.get(4)).onset(), 0);
        assertEquals(2.5, map.get(notes.get(6)).onset(), 0);
        assertEquals(2.5, map.get(notes.get(11)).onset(), 0);
    }

    @Test public void avoidUnrelatedOrSeparatedAttacksAndIncompleteAnchors() {
        for (var notes : List.of(phrase(4, .59f, 1.5), phrase(3, .71f, 1.5), phrase(3, .59f, 1))) {
            var map = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            PairedChordSequence.place(notes, map, 3);
            assertTrue(map.isEmpty());
        }
    }
}
