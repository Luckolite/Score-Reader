// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class RestClosedPulsesTest {
    private static ScorePageInterpretation repeated(boolean duplicate) {
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        bars.add(new MeasureRegion(.02f, .14f, .1f, .9f));
        bars.add(new MeasureRegion(.15f, .54f, .1f, .9f));
        bars.add(new MeasureRegion(.55f, .94f, .1f, .9f));
        for (int m = 0; m < 3; m++) {
            for (int hand = 0; hand < 2; hand++) {
                for (float x : m == 0 ? new float[]{.7f} : new float[]{.1f, .82f})
                    for (int step : new int[]{1, 5}) notes.add(new ScoreNoteEvent(m, x, step, hand, 2,
                            .3f + hand * .4f, false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0));
            }
            if (m > 0) {
                rests.add(new ScoreRestEvent(m, .34f, .3f, .04f, 0, 2, .5));
                int hand = m == 1 || duplicate ? 0 : 1;
                float x = duplicate && m == 2 ? .34f : .58f;
                rests.add(new ScoreRestEvent(m, x, .3f + hand * .4f, .04f, hand, 2, .5));
            }
        }
        return new ScorePageInterpretation(bars, notes).withRests(rests);
    }

    @Test public void staggeredSurvivingRestsPreserveTheSecondSlotAndPickup() {
        var score = repeated(false);
        var placements = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        assertEquals(2, RestClosedPulses.resolve(score, placements));
        assertEquals(score.notes().size(), placements.size());
        for (var n : score.notes())
            assertEquals(n.measureIndex() == 0 || n.positionInMeasure() < .2 ? 0 : 1.5,
                    placements.get(n).onset(), 0);
    }

    @Test public void duplicateRestsAndOtherMetersDoNotSupplyClosure() {
        for (var score : List.of(repeated(true),
                repeated(false).withMeterChanges(List.of(new ScoreMeterChange(0, 3, 8))))) {
            var placements = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            assertTrue(RestClosedPulses.resolve(score, placements) != 2);
            assertTrue(placements.isEmpty());
        }
    }
}
