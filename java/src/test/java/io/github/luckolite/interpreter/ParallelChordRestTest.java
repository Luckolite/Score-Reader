// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class ParallelChordRestTest {
    private static ScorePageInterpretation score(float shift, double gap) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int hand = 0; hand < 2; hand++) {
            rests.add(new ScoreRestEvent(0, .75f, .3f + .4f * hand, .04f, hand, 2, hand == 0 ? .25 : gap));
            for (int step : new int[]{1, 5}) {
                for (int i = 0; i < 4; i++) {
                    int beam = i == 2 ? 0 : hand == 0 && i == 1 ? 3 : 2;
                    int dots = i == 0 || hand == 1 && i == 3 ? 1 : 0;
                    float x = new float[] {.13f, .32f, .5f, .86f}[i];
                    notes.add(new ScoreNoteEvent(0, x + shift * hand, step, hand, 2, .3f + .4f * hand,
                            false, dots, beam, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beam == 0 ? 1 : 0)
                            .withStemDirection(1));
                }
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withRests(rests).withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
    }

    @Test public void pairedRestsAndSimultaneousChordsProveTheShorterDurations() {
        var score = score(.005f, .25);
        var out = GrandStaffPulseClock.resolve(score);
        assertEquals(.125, out.get(score.notes().get(9)).duration(), 0);
        assertEquals(.5, out.get(score.notes().get(10)).onset(), 0);
        assertEquals(1.75, out.get(score.notes().get(11)).onset(), 0);
    }

    @Test public void independentAttacksOrDifferentRestsVeto() {
        for (var score : List.of(score(.06f, .25), score(0, .5)))
            assertFalse(GrandStaffPulseClock.resolve(score).containsKey(score.notes().get(9)));
    }
}
