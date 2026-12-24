// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DottedReentryTest {
    private static ScoreNoteEvent note(float x, int dots, int beams, int beats, int stem) {
        return new ScoreNoteEvent(0, x, stem == 1 ? 6 : 1, 1, 2, .7f, false, dots,
                beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beats).withStemDirection(stem);
    }

    private static boolean restored(float nextX, boolean fullBass) {
        var first = note(.06f, 1, 1, 0, 1);
        var next = note(nextX, 0, 1, 0, 1);
        var notes = List.of(first, note(.061f, fullBass ? 1 : 0, 0, 2, -1),
                new ScoreNoteEvent(0, .2f, 3, 0, 2, .25f, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2),
                next, note(.67f, 0, 0, 1, 1));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
        var plan = GrandStaffPulseClock.resolve(score);
        return new GrandStaffPulseClock.Placement(0, 1.5, 3).equals(plan.get(first))
                && new GrandStaffPulseClock.Placement(1.5, .5, 3).equals(plan.get(next));
    }

    @Test public void sustainedLowerVoiceConfirmsLongDottedAttack() {
        assertTrue(restored(.52f, true));
    }

    @Test public void preserveShortSpacingAndPartialSupport() {
        assertFalse(restored(.3f, true));
        assertFalse(restored(.52f, false));
    }
}
