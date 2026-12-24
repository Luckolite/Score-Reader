// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class ContinuedSixthsTest {
    private static ScoreNoteEvent note(int hand, int stem, float x, int beams) {
        return new ScoreNoteEvent(0, x, stem * 3, hand, 2, .25f + hand * .4f, false,
                0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> row(int beats, int hand, float shift, int lastBeam) {
        var notes = new ArrayList<ScoreNoteEvent>();
        int count = 6 * beats;
        int stem = hand == 0 ? 1 : -1;
        for (int i = 0; i < count - 3; i++)
            notes.add(note(hand, stem, (i + 1f) / (count + 1), 2).withTupletRatio(3, 2));
        for (int i = count - 3; i < count; i++) {
            float x = (i + 1f) / (count + 1);
            notes.add(note(1 - hand, stem, x + (i == count - 2 ? shift : 0), i == count - 1 ? 2 : 0));
        }
        notes.add(note(1 - hand, -stem, (count - 2f) / (count + 1), 1).withTupletRatio(3, 2));
        notes.add(note(1 - hand, -stem, (float) count / (count + 1), lastBeam).withTupletRatio(3, 2));
        return notes;
    }

    @Test public void finalThreeSlotsContinueAcrossStaves() {
        for (int beats : new int[]{2, 3}) for (int hand = 0; hand < 2; hand++) {
            var row = row(beats, hand, 0, 2);
            var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            CrossStaffTupletRun.continuedSixths(row, beats, out);
            assertEquals(3, out.size());
            for (int i = 6 * beats - 3; i < 6 * beats; i++) {
                assertEquals(i / 6., out.get(row.get(i)).onset(), 1e-7);
                assertEquals(1./6, out.get(row.get(i)).duration(), 1e-7);
            }
        }
    }

    @Test public void spacingAndIndependentPairMustAgree() {
        for (var row : List.of(row(2, 1, .03f, 2), row(2, 1, 0, 1))) {
            var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            CrossStaffTupletRun.continuedSixths(row, 2, out);
            assertTrue(out.isEmpty());
        }
    }
}
