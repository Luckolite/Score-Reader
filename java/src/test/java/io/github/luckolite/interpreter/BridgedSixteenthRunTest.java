// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class BridgedSixteenthRunTest {
    private static List<ScoreNoteEvent> run(boolean bridge, int bass) {
        var row = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 8; i++) {
            int hand = i < 3 ? 1 : 0;
            var n = new ScoreNoteEvent(0, .08f + i * .08f, i, hand, 2, hand == 1 ? .7f : .3f,
                    false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(hand == 1 ? 1 : -1);
            row.add(i == 2 || bridge && i == 3 ? n.withCrossStaffBeam() : n);
        }
        row.add(new ScoreNoteEvent(0, .08f, bass, 1, 2, .7f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1));
        return row;
    }

    private static ScorePageInterpretation score(List<ScoreNoteEvent> row) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), row);
    }

    @Test public void upperContinuationFollowsLowerBeamWithoutCountingHeldAttack() {
        var row = run(true, 0);
        var result = GrandStaffPulseClock.resolve(score(row));
        assertEquals(8, result.size());
        for (int i = 0; i < 8; i++) {
            assertEquals(i * .25, result.get(row.get(i)).onset(), 0);
            assertEquals(.25, result.get(row.get(i)).duration(), 0);
        }
        assertFalse(result.containsKey(row.get(8)));
    }

    @Test public void bothBeamEndsAndSharedPitchAreRequired() {
        assertTrue(GrandStaffPulseClock.resolve(score(run(false, 0))).isEmpty());
        assertTrue(GrandStaffPulseClock.resolve(score(run(true, 2))).isEmpty());
    }

    @Test public void rejectMissingColumnAndOtherMeter() {
        var row = run(true, 0);
        row.remove(5);
        assertTrue(GrandStaffPulseClock.resolve(score(row)).isEmpty());
        var other = score(run(true, 0)).withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
        assertTrue(GrandStaffPulseClock.resolve(other).isEmpty());
    }
}
