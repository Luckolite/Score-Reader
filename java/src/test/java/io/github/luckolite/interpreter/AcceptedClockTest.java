// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class AcceptedClockTest {
    private static ScoreNoteEvent head(int bar, float x, int staff, float y, boolean grace) {
        return new ScoreNoteEvent(bar, x, 2, staff, 2, y, false, 0, grace ? 1 : 0, 0,
                grace ? 0 : 4, 1, 0, grace ? NoteOrnament.GRACE : 0, staff == 1 ? 18 : 30,
                false, 0, false, 0, 0, 1, grace ? (staff == 1 ? 1 : -1) : 0,
                ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL, 0, null);
    }

    @Test
    public void twoStaffRunPreservesOwnerAndReleasesScope() throws IOException {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++) {
            notes.add(head(bar, .04f, 1, .76f, false));
            for (int i = 0; i < 6; i++)
                notes.add(head(bar, .12f + .1f*i, i < 3 ? 1 : 0, .72f - .08f*i, true));
            notes.add(head(bar, .78f, 0, .18f, false));
        }
        var page = new ScorePageInterpretation(
                List.of(new MeasureRegion(0, .5f, 0, 1, 0), new MeasureRegion(.5f, 1, 0, 1, 0)),
                List.copyOf(notes), 1, List.of(), List.of(), List.of(new ScoreMeterChange(0, 4, 4)), List.of());
        try (var scope = AcceptedClock.open(page, true)) {
            assertEquals(16, scope.placements().size());
            var last = AcceptedClock.find(notes.get(14), notes, 4);
            assertEquals(15, last.written().principalIndex());
            assertEquals(5, last.written().ordinal());
            assertEquals(.8, last.onset() + last.duration(), 1e-8);
            var owner = AcceptedClock.find(notes.get(15), notes, 4);
            assertEquals(.8, owner.onset(), 1e-8);
            assertEquals(4, owner.written().durationBeats(), 1e-8);
            assertNull(AcceptedClock.find(notes.get(15), notes, 3));
            notes.set(0, head(0, .04f, 1, .76f, false));
            assertNull(AcceptedClock.find(notes.get(15), notes, 4));
        }
        assertNull(AcceptedClock.find(page.notes().get(15), page.notes(), 4));
        try {
            AcceptedClock.open(page, false).close();
            fail("Unmarked page accepted");
        } catch (IOException expected) {
            assertNull(AcceptedClock.find(page.notes().get(15), page.notes(), 4));
        }
    }
}
