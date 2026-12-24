// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DisplacedSecondTest {
    private static ScoreNoteEvent n(float x, int staff, int step, int duration) {
        return new ScoreNoteEvent(0, x, step, staff, 2, staff == 0 ? .2f : .7f,
                false, 0, duration == 0 ? 1 : 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                duration).withStemDirection(staff == 0 ? 1 : -1);
    }

    private static boolean restored(int step, float anchor, int held) {
        var upper = n(.31f, 0, 6, 0);
        var row = List.of(n(.11f, 0, 3, 1), n(.11f, 0, 6, 1),
                upper, n(.34f, 0, 0, 0), n(.34f, 0, step, 0),
                n(.45f, 0, 0, 0), n(.45f, 0, 4, 0), n(.45f, 0, 6, 0),
                n(.58f, 0, 4, 1), n(.8f, 0, 5, 1),
                n(.11f, 1, 0, 1), n(anchor, 1, 3, held), n(.8f, 1, 0, 1));
        var result = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        PairedChordSequence.place(row, result, 4);
        return new GrandStaffPulseClock.Placement(1, .5, 4).equals(result.get(upper));
    }

    @Test public void twoClosedLinesSupportDisplacedSecond() {
        assertTrue(restored(1, .32f, 2));
    }

    @Test public void requireSecondAndCompleteAlignedSupport() {
        assertFalse(restored(3, .32f, 2));
        assertFalse(restored(1, .39f, 2));
        assertFalse(restored(1, .32f, 1));
    }
}
