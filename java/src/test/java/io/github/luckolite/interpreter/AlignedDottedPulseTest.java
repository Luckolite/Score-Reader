// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class AlignedDottedPulseTest {
    private static ScorePageInterpretation score(float middle, boolean dotted, boolean complete) {
        var row = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 3; i++)
            row.add(new ScoreNoteEvent(0, i == 1 ? middle : .05f + .3f * i, 2, 0, 2, .3f, false,
                    i == 1 && !dotted ? 0 : 1, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1));
        for (int i = 0; i < (complete ? 9 : 8); i++)
            row.add(new ScoreNoteEvent(0, .05f + .1f * i, 5 + i % 3, 0, 2, .2f, false,
                    0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), row)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 9, 8)))
                .withRests(List.of(new ScoreRestEvent(0, .65f, .7f, .04f, 1, 2, 1.5)));
    }

    @Test public void dottedVoiceSharesThreeAttacksAgainstEighthRun() {
        var score = score(.35f, true, true);
        var result = GrandStaffPulseClock.resolve(score);
        for (int i = 0; i < 3; i++) {
            var p = result.get(score.notes().get(i));
            assertEquals(1.5 * i, p.onset(), 0);
            assertEquals(1.5, p.duration(), 0);
            assertEquals(4.5, p.span(), 0);
        }
    }

    @Test public void rejectMisalignmentMissingDotOrIncompleteSupport() {
        for (var score : List.of(score(.45f, true, true), score(.35f, false, true), score(.35f, true, false)))
            assertFalse(GrandStaffPulseClock.resolve(score).containsKey(score.notes().get(1)));
    }
}
