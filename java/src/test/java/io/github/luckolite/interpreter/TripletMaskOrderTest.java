// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class TripletMaskOrderTest {
    private static int candidate(int... directions) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var tail = new ArrayList<Integer>();
        for (int direction : directions) {
            tail.add(notes.size());
            notes.add(new ScoreNoteEvent(0, notes.size() * .1f, 4, 1, 2, .72f, false,
                    0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(direction));
        }
        return RepeatedBeamedTriplets.closingTipIndex(notes, tail);
    }

    @Test public void tipCanRemainAfterInteriorMaskIsRemoved() {
        assertEquals(6, candidate(1, 1, 1, -1, 0, -1, 1, -1));
        assertEquals(5, candidate(1, 1, 1, -1, -1, 1, -1));
    }

    @Test public void interiorOnlyAndCleanGroupsHaveNoTipCandidate() {
        assertEquals(-1, candidate(1, 1, 1, -1, 0, -1, -1));
        assertEquals(-1, candidate(1, 1, 1, -1, -1, -1));
    }
}
