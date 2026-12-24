// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.junit.Test;

public class RestAbovePedalTest {
    @Test public void enteringHalfNoteKeepsTheFollowingTie() {
        var lower = new ScoreNoteEvent(0, .12f, 0, 0, 1, .6f, true, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 4).withLeadingRest(2);
        var high = new ScoreNoteEvent(0, .57f, 5, 0, 1, .4f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withStemDirection(1);
        var tied = new ScoreNoteEvent(1, .12f, 5, 0, 1, .4f, true, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 4);
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, .5f, 0, 1),
                new MeasureRegion(.5f, 1, 0, 1)), List.of(lower, high, tied));
        var page = score.withRests(List.of(new ScoreRestEvent(0, .10f, .30f, .04f, 0, 1, 2)));
        assertEquals(2, ClosingAttack.align(page, high, page.notes(), 4, 2.25), 0);
        assertEquals(2.25, ClosingAttack.align(score, high, score.notes(), 4, 2.25), 0);
        var other = score.withRests(List.of(new ScoreRestEvent(0, .10f, .65f, .04f, 0, 1, 2)));
        assertEquals(2.25, ClosingAttack.align(other, high, other.notes(), 4, 2.25), 0);
    }
}
