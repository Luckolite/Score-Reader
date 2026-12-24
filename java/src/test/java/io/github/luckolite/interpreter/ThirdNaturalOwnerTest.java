// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ThirdNaturalOwnerTest {
    private static final ScoreNoteEvent LOW = note(0, 0, 3, ScoreNoteEvent.ACCIDENTAL_FLAT);
    private static final ScoreNoteEvent HIGH = note(0, 0, 5, ScoreNoteEvent.ACCIDENTAL_NATURAL);

    private static ScoreNoteEvent note(int bar, int staff, int step, int accidental) {
        return new ScoreNoteEvent(bar, .5f, step, staff, 2, .5f, false, 0, 0, accidental, 1);
    }

    private static boolean owns(ScoreNoteEvent n) {
        return OmrScoreInterpreter.upperNaturalOwner(LOW, n, 70, 80, 100, 101, 81, 20);
    }

    @Test public void onlyAnAlignedThirdCanClaimTheNatural() {
        assertTrue(owns(HIGH));
        assertFalse(owns(HIGH.withStaffStep(6)));
        assertFalse(owns(HIGH.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY)));
        assertFalse(OmrScoreInterpreter.upperNaturalOwner(LOW, HIGH, 70, 80, 100, 115, 80, 20));
        assertFalse(OmrScoreInterpreter.upperNaturalOwner(LOW, HIGH, 70, 80, 100, 100, 95, 20));
    }

    @Test public void barStaffAndTieBoundariesAreRespected() {
        assertFalse(owns(note(1, 0, 5, ScoreNoteEvent.ACCIDENTAL_NATURAL)));
        assertFalse(owns(note(0, 1, 5, ScoreNoteEvent.ACCIDENTAL_NATURAL)));
        assertFalse(owns(HIGH.withIncomingTie(ScoreNoteEvent.ACCIDENTAL_NATURAL)));
        assertFalse(owns(HIGH.withCrossStaffBeam()));
    }
}
