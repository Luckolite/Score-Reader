// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class InsetMeterOwnersTest {
    private static ScoreNoteEvent note(int staff, int x, int step, int stem) {
        return new ScoreNoteEvent(0, x / 200f, step, staff, 2, .5f, false,
                0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1, 1, 0, 0, -1, false,
                0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }
    private static boolean owns(ScoreNoteEvent... notes) {
        return PairedStaffHeader.insetOwners(List.of(notes), 200, 20, 50, 32);
    }
    final ScoreNoteEvent high = note(0, 2, 8, 0), low = note(1, 5, 6, 0);
    final ScoreNoteEvent digit = note(0, 68, 2, 0), attack = note(0, 134, 4, -1);

    @Test public void isolatedGlyphInPairedHeader() {
        assertTrue(owns(high, low, digit, attack));
    }
    @Test public void noLaterAttack() {
        assertFalse(owns(high, low, digit));
    }
    @Test public void noDuplicateKeyInk() {
        assertFalse(owns(high, digit, attack));
        assertFalse(owns(high, high, low, digit, attack));
    }
    @Test public void noMeterAlias() {
        assertFalse(owns(high, low, attack));
    }
    @Test public void protectPlayedNotes() {
        assertFalse(owns(high, low, note(0, 67, 2, 1), attack));
        assertFalse(owns(high, low, digit, note(0, 97, 2, 1), attack));
    }
}
