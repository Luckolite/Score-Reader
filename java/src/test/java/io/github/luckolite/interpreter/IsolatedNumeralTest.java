// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class IsolatedNumeralTest {
    private final MeasureRegion bar = new MeasureRegion(.2f, .7f, .1f, .9f);
    private final PairedStaffHeader.Evidence sign = new PairedStaffHeader.Evidence(
            30, 18, 2, new ScoreMeterChange(0, 6, 8), 185, 215);
    private final ScoreNoteEvent digit = note(0, 6, 1), high = note(.2f, 4, 0), low = note(.2f, 2, 1);

    private static ScoreNoteEvent note(float x, int step, int staff) {
        return new ScoreNoteEvent(0, x, step, staff, 2, .3f + .4f * staff,
                false, 0, 0, 1, 1).withStemDirection(-1);
    }

    @Test public void isolatesLoneNumeratorWithoutReplacingClefsOrSignature() {
        var proof = PairedStaffHeader.isolatedNumeral(sign, bar, 1000, List.of(digit, high, low));
        assertNotNull(proof);
        assertEquals(0, proof.fifths());
        assertEquals(-1, proof.upper());
        assertEquals(-1, proof.lower());
        assertEquals(sign.meter(), proof.meter());
    }

    @Test public void keepsUnisonChordAndCloseAttack() {
        assertNull(PairedStaffHeader.isolatedNumeral(sign, bar, 1000, List.of(digit, note(0, 6, 0), high, low)));
        assertNull(PairedStaffHeader.isolatedNumeral(sign, bar, 1000, List.of(digit, note(.04f, 6, 0), low)));
        assertNull(PairedStaffHeader.isolatedNumeral(sign, bar, 1000, List.of(digit, high)));
        assertNull(PairedStaffHeader.isolatedNumeral(sign, bar, 1000, List.of(note(0, 4, 1), high, low)));
    }
}
