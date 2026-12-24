// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class AlignedEighthVoiceTest {
    private static ScoreNoteEvent note(float x, int hand, int beams, int stem) {
        return new ScoreNoteEvent(0, x, 4, hand, 2, hand == 0 ? .3f : .7f, false,
                0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> paired() {
        var row = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 8; i++) {
            row.add(note(.07f + i * .12f, 0, 1, 1));
            row.add(note(.06f + i * .12f, 1, 1, -1));
        }
        return row;
    }

    @Test public void independentHeldNotesDoNotConsumeEighthSlots() {
        var row = paired();
        var held = note(.08f, 0, 0, -1);
        var satellite = note(.43f, 0, 2, 0);
        row.add(held);
        row.add(satellite);
        Collections.reverse(row);
        var result = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        AlignedEighthVoice.place(row, 4, result);
        assertEquals(17, result.size());
        assertFalse(result.containsKey(held));
        assertEquals(1.5, result.get(satellite).onset(), 0);
        assertEquals(.5, result.get(satellite).duration(), 0);
        assertEquals(3.5, result.get(row.get(2)).onset(), 0);
    }

    @Test public void skipSplitSubdivisionsAndContradictoryStems() {
        var row = paired();
        var result = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        row.add(note(.43f, 0, 2, -1));
        AlignedEighthVoice.place(row, 4, result);
        assertFalse(result.containsKey(row.get(0)));
        result.clear();
        row.set(16, note(.43f, 0, 1, -1));
        AlignedEighthVoice.place(row, 4, result);
        assertFalse(result.containsKey(row.get(0)));
        result.clear();
        row.set(16, note(.43f, 0, 1, 1).withTupletRatio(3, 2));
        AlignedEighthVoice.place(row, 4, result);
        assertTrue(result.isEmpty());
    }

    @Test public void requireSupportFromTheOtherStaff() {
        var row = paired();
        row.removeIf(n -> n.staffIndex() == 1);
        for (int i = 0; i < 8; i++) row.add(note(.12f + .12f * i, 1, 1, -1));
        var result = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        AlignedEighthVoice.place(row, 4, result);
        assertTrue(result.isEmpty());
    }
}
