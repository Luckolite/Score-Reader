// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import io.github.luckolite.interpreter.ScoreBeamSource.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public class RepeatedDivisionTest {
    private static ScorePageInterpretation score(boolean match, boolean beam) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var sources = new ArrayList<Optional<Anchor>>();
        float[] positions = {.10f, .26f, .42f, .58f, .7f, .84f, .94f};
        int[] steps = {1, 3, 4, 3, 2, 3, 5};
        for (int bar = 0; bar < 2; bar++) {
            for (int i = 0; i < positions.length; i++) {
                int level = i < 3 ? 0 : i == 5 ? 2 : 1;
                int step = steps[i] + 2 * bar + (!match && bar == 1 && i == 2 ? 1 : 0);
                var n = new ScoreNoteEvent(bar, positions[i], step, 0, 2, .3f, false,
                        i == 4 ? 1 : 0, level, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, level == 0 ? 1 : 0)
                        .withStemDirection(1);
                if (bar == 1 && i >= 2) n = n.withTupletRatio(3, 2);
                sources.add(Optional.of(new Anchor(0, notes.size())));
                notes.add(n);
            }
        }
        var pair = List.of(new Column(List.of(new Anchor(0, 5))), new Column(List.of(new Anchor(0, 6))));
        var groups = List.of(new Group("end", pair, List.of(beam ? 1 : 3), List.of()));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .5f, 0, 1),
                new MeasureRegion(.5f, 1, 0, 1)), notes)
                .withBeamSource(new ScoreBeamSource(groups, List.of(), sources));
    }

    @Test public void transposedPhraseConfirmsConsecutiveDividedPulses() {
        var s = PairedWrittenTriplets.apply(score(true, true), null);
        for (int i = 0; i < 7; i++) assertEquals(i < 2 ? 1 : 3, s.notes().get(i).tupletDivisor());
        assertSame(s, PairedWrittenTriplets.apply(s, null));
    }

    @Test public void wrongContourOrDifferentClosingRailVetoesTheTransfer() {
        for (var s : List.of(score(false, true), score(true, false)))
            assertSame(s, PairedWrittenTriplets.apply(s, null));
    }
}
