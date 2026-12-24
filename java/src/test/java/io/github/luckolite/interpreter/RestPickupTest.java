// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RestPickupTest {
    private static ScorePageInterpretation opening(int beams, int hand, float x, double silence) {
        var bars = List.of(new MeasureRegion(.1f, .3f, .1f, .9f), new MeasureRegion(.32f, .8f, .1f, .9f));
        var digit = new ScoreNoteEvent(0, .25f, 6, 0, 2, .28f, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1);
        var note = new ScoreNoteEvent(0, .7f, 4, 0, 2, .32f, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1);
        var rest = new ScoreRestEvent(0, x, .7f, .08f, hand, 2, silence);
        return new ScorePageInterpretation(bars, List.of(digit, note, new ScoreNoteEvent(
                1, .1f, 3, 0, 2, .3f, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1)),
                0, List.of(), List.of(), List.of(), List.of(rest));
    }

    @Test public void requiresMatchingSilenceInTheOtherHand() {
        assertTrue(PairedStaffHeader.restPickupCandidate(opening(0, 1, .73f, .5)));
        assertFalse(PairedStaffHeader.restPickupCandidate(opening(0, 0, .73f, .5)));
        assertFalse(PairedStaffHeader.restPickupCandidate(opening(0, 1, .73f, 1)));
        assertFalse(PairedStaffHeader.restPickupCandidate(opening(0, 1, .4f, .5)));
    }

    @Test public void protectsBeamedPairAndConflictingSignature() {
        assertFalse(PairedStaffHeader.restPickupCandidate(opening(1, 1, .73f, .5)));
        assertFalse(PairedStaffHeader.restPickupCandidate(opening(0, 1, .73f, .5)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)))));
    }
}
