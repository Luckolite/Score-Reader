// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class RepeatedRestOpeningTest {
    private static ScoreNoteEvent note(int bar, float x, int step, int beams, int beats) {
        return new ScoreNoteEvent(bar, x, step, 0, 2, .3f, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beats).withStemDirection(1);
    }

    private static ScorePageInterpretation page(int repeatedStep, int lastDuration) {
        var row = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < 2; i++) {
            rests.add(new ScoreRestEvent(i, .1f, .3f, .05f, 0, 2, .5));
            row.add(note(i, .2f, 4, 2 - i, 0).withLeadingRest(.5f));
            row.add(note(i, .2f, 6, 2 - i, 0).withLeadingRest(.5f));
            row.add(note(i, .3f, i == 0 ? 1 : repeatedStep, 2, 0));
            row.add(note(i, .4f, 3, 0, 1));
            row.add(note(i, .7f, 6, 0, i == 0 ? 1 : lastDuration));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .5f, 0, 1),
                new MeasureRegion(.5f, 1, 0, 1)), row).withRests(rests)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
    }

    @Test public void intactCopyAndBarClosureRepairOnlyTheDamagedLane() {
        var score = page(1, 1);
        var result = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        RestClosedPulses.resolve(score, result);
        assertEquals(5, result.size());
        assertEquals(.25, result.get(score.notes().get(5)).duration(), 0);
        assertEquals(.75, result.get(score.notes().get(7)).onset(), 0);
        assertEquals(2, result.get(score.notes().get(9)).onset(), 0);
    }

    @Test public void rejectDifferentFollowingPitchAndUnclosedBar() {
        for (var score : List.of(page(2, 1), page(1, 2))) {
            var result = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            RestClosedPulses.resolve(score, result);
            assertTrue(result.isEmpty());
        }
    }
}
