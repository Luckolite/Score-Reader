// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class RepeatedTripletOpeningTest {
    private static ScoreNoteEvent note(int bar, float x, int stem, int beams, int beats, int dots) {
        return new ScoreNoteEvent(bar, x, 5, 0, 2, .3f, false,
                dots, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beats).withStemDirection(stem);
    }

    private static ScorePageInterpretation page(float secondGap, boolean anchor, boolean dotted) {
        var row = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++) {
            if (anchor) row.add(note(bar, .1f, -1, 0, 4, 0));
            row.add(note(bar, .1f, 1, 1, 0, 0));
            row.add(note(bar, .2f, 1, 1, 0, 0));
            row.add(note(bar, .2f + (bar == 1 ? secondGap : .1f), 1, 1, 0, 0));
            row.add(note(bar, .4f, 1, 0, 2, dotted ? 1 : 0));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .5f, .1f, .9f),
                new MeasureRegion(.5f, 1, .1f, .9f)), row);
    }

    @Test public void repeatedOverrunsCloseWithoutChangingHeldVoice() {
        var source = page(.1f, true, true);
        var fixed = RepeatedTripletOpening.apply(source, null);
        for (int i = 0; i < 10; i++) {
            if (i % 5 == 0 || i % 5 == 4) assertEquals(source.notes().get(i), fixed.notes().get(i));
            else assertEquals(source.notes().get(i).withTupletRatio(3, 2), fixed.notes().get(i));
        }
        assertSame(fixed, RepeatedTripletOpening.apply(fixed, null));
    }

    @Test public void requireRepetitionAnchorAndExactClosure() {
        for (var source : List.of(page(.15f, true, true), page(.1f, false, true), page(.1f, true, false)))
            assertSame(source, RepeatedTripletOpening.apply(source, null));
    }

    @Test public void explicitOtherMeterWins() {
        var source = page(.1f, true, true);
        assertSame(source, RepeatedTripletOpening.apply(source, new ScoreMeterChange(0, 6, 8)));
    }

    @Test public void aStemmedAttackCannotBePartOfTheTimeSign() {
        var source = page(.1f, true, true);
        var row = new ArrayList<>(source.notes());
        row.add(0, note(0, .05f, 1, 0, 1, 0));
        var score = new ScorePageInterpretation(source.measures(), row);
        assertSame(score, PairedStaffHeader.commonNoteAliases(score, null, null, 0, 0));
    }
}
