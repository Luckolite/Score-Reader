// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class TerminalTripletRestTest {
    private static ScoreNoteEvent n(int hand, float x, int flags) {
        return new ScoreNoteEvent(0, x, 3, hand, 2, hand == 0 ? .3f : .7f, false, 0, flags, 2, 1 - flags)
                .withStemDirection(1);
    }

    private static ScorePageInterpretation bar(float x, boolean thirds) {
        var notes = new ArrayList<>(List.of(n(0, .08f, 0), n(0, .56f, 1).withFollowingRest(.5f), n(0, .88f, 1)));
        for (int i = 0; i < 6; i++) {
            var chord = n(1, .08f + .16f * i, 1);
            notes.add(i < 3 && thirds ? chord.withTupletRatio(3, 2) : chord);
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .9f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)))
                .withRests(List.of(new ScoreRestEvent(0, x, .3f, .05f, 0, 2, .5)));
    }

    @Test public void sharedClosingRestNeedsAnIndependentTripletGrid() {
        var fixed = PairedWrittenTriplets.closingRest(bar(.72f, true), null);
        assertEquals(1.0 / 3, fixed.rests().get(0).durationBeats(), .00001);
        assertEquals(1.0 / 3, fixed.notes().get(1).followingRestBeats(), .00001);
        assertEquals(3, fixed.notes().get(2).tupletDivisor());
        assertEquals(3, fixed.notes().get(8).tupletDivisor());
        var offset = bar(.78f, true);
        assertSame(offset, PairedWrittenTriplets.closingRest(offset, null));
        var straight = bar(.72f, false);
        assertSame(straight, PairedWrittenTriplets.closingRest(straight, null));
    }
}
