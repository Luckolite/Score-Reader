// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class DottedChordCloseTest {
    private static ScorePageInterpretation score(float restX, int dots, boolean reverse) {
        var notes = new ArrayList<ScoreNoteEvent>();
        int anchor = reverse ? 0 : 1;
        for (int hand = 0; hand < 2; hand++) {
            for (int i = 0; i < (hand == anchor ? 2 : 3); i++) {
                boolean dotted = i == 1 && hand == anchor;
                for (int step : new int[]{2, 6}) {
                    float x = new float[]{.1f, .55f, .86f}[i];
                    notes.add(new ScoreNoteEvent(0, x + .005f * hand, step, hand, 2,
                            .3f + .4f * hand, false, dotted ? dots : 0, i == 0 ? 0 : 1,
                            ScoreNoteEvent.ACCIDENTAL_FROM_KEY, i == 0 ? 1 : 0)
                            .withStemDirection(i == 2 ? -1 : 1)
                            .withFollowingRest(dotted ? .25f : 0));
                }
            }
        }
        var rest = new ScoreRestEvent(0, restX, .3f + .4f * anchor, .04f, anchor, 2, .25);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withRests(List.of(rest)).withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
    }

    @Test public void eitherHandCanProveTheClosingSixteenth() {
        for (boolean reverse : new boolean[]{false, true}) {
            var score = score(.86f, 1, reverse);
            var out = GrandStaffPulseClock.resolve(score);
            int first = reverse ? 6 : 2;
            assertEquals(.75, out.get(score.notes().get(first)).duration(), 0);
            assertEquals(1.75, out.get(score.notes().get(first + 2)).onset(), 0);
            assertEquals(.25, out.get(score.notes().get(first + 3)).duration(), 0);
        }
    }

    @Test public void detachedRestOrAbsentDotLeavesIndependentEighthsAlone() {
        for (var score : List.of(score(.77f, 1, false), score(.86f, 0, false)))
            assertFalse(GrandStaffPulseClock.resolve(score).containsKey(score.notes().get(2)));
    }
}
