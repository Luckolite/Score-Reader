// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class DividedChordPulseTest {
    private static ScoreNoteEvent note(float x, int hand, int stem, int step, int duration) {
        return new ScoreNoteEvent(0, x, step, hand, 2, .25f + .4f * hand, false,
                duration == 3 ? 1 : 0, duration == 0 ? 1 : 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                duration == 3 ? 1 : duration).withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> dotted(int guide, int opening, float middle) {
        int hand = 1 - guide;
        return List.of(note(.1f, guide, 1, 3, 2), note(.1f, guide, 1, 6, 2),
                note(.1f, hand, -1, 1, opening), note(.1f, hand, 1, 5, 1),
                note(middle, hand, 1, 6, 1), note(.79f, hand, -1, 2, 0));
    }

    @Test public void heldChordAndDottedLineKeepSeparateReleases() {
        for (int hand = 0; hand < 2; hand++) {
            var notes = dotted(hand, 3, .55f);
            var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            PairedChordSequence.place(notes, out, 2);
            assertEquals(1.5, out.get(notes.get(2)).duration(), 0);
            assertEquals(1, out.get(notes.get(3)).duration(), 0);
            assertEquals(1.5, out.get(notes.get(5)).onset(), 0);
        }
    }

    @Test public void opposingStemCanShareTheBeatWithItsBeamedPartner() {
        var notes = List.of(note(.1f, 0, 1, 3, 1), note(.52f, 0, 1, 4, 1),
                note(.1f, 1, -1, 2, 1), note(.52f, 1, -1, 4, 0),
                note(.55f, 1, 1, 5, 0), note(.78f, 1, -1, 3, 0));
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        PairedChordSequence.place(notes, out, 2);
        assertEquals(.5, out.get(notes.get(3)).duration(), 0);
        assertEquals(1, out.get(notes.get(4)).onset(), 0);
        assertEquals(1, out.get(notes.get(4)).duration(), 0);
    }

    @Test public void repeatedPulsesCanSupportASustainedDyad() {
        var notes = List.of(note(.08f, 0, 1, 2, 1), note(.51f, 0, 1, 3, 1),
                note(.85f, 0, 1, 4, 1), note(.08f, 1, -1, 1, 1),
                note(.10f, 1, 1, 5, 0), note(.10f, 1, 1, 8, 0),
                note(.51f, 1, -1, 2, 1), note(.85f, 1, 1, 6, 1), note(.85f, 1, -1, 1, 1));
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        PairedChordSequence.place(notes, out, 3);
        assertEquals(2, out.get(notes.get(4)).duration(), 0);
        assertEquals(2, out.get(notes.get(7)).onset(), 0);
    }

    @Test public void uncertainSplitOrMissingDotKeepsTheExistingClock() {
        for (var row : List.of(dotted(1, 3, .25f), dotted(0, 1, .55f))) {
            var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            PairedChordSequence.place(row, out, 2);
            assertTrue(out.isEmpty());
        }
    }
}
