// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.ScoreExpressiveEvent.*;
import static org.junit.Assert.*;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public final class TempoNumberTest {
    private static ScorePageInterpretation source(int first, boolean pickup, boolean start) {
        var score = new ScorePageInterpretation(
                List.of(new MeasureRegion(.1f, .9f, .1f, .3f), new MeasureRegion(.1f, .9f, .5f, .8f)),
                List.of(new ScoreNoteEvent(0, .15f, 0, 0, 1, .2f, false, 0, 0, 0, 1),
                        new ScoreNoteEvent(1, .15f, 1, 0, 1, .6f, false, 0, 0, 0, 1)),
                first, List.of(), List.of(new ScoreTempoChange(0, 0, start ? 100 : 150)), List.of(),
                List.of(), List.of(), List.of()).withOpeningPickup(pickup);
        if (!start) return score;
        var event = new ScoreExpressiveEvent("faster", Kind.UNRESOLVED_DIRECTION,
                Optional.of(new ScoreAnchor(0, 0)), Optional.empty(), Scope.UNRESOLVED, 0, 1,
                Optional.of("expression-column:0:0:1:" + Float.floatToIntBits(.15f)), Strength.UNSPECIFIED, "",
                List.of(new Evidence("printed-expression-word", 0, .2f, 0, 1, "faster"),
                        new Evidence(PrintedTempoSpans.OPEN_HINT + "2", 0, .9f, 0, 1, "faster")));
        return score.withExpressiveEvents(List.of(event));
    }

    private static boolean linked(ScorePageInterpretation left, ScorePageInterpretation right) {
        return PrintedTempoSpanPages.resolve(List.of(left, right)).get(0).expressiveEvents().get(0).end().isPresent();
    }

    @Test public void numberedPickupCountsAsWrittenZero() {
        for (int first : new int[] {0, 1}) {
            var left = source(first, true, true);
            assertTrue(linked(left, source(2, false, false)));
            assertFalse(linked(left, source(3, false, false)));
            assertFalse(linked(left, source(18, false, false)));
        }
    }

    @Test public void unknownNumberAndExplicitMovementStartAreDifferent() {
        var left = source(0, false, true);
        assertTrue(linked(left, source(0, false, false)));
        assertFalse(linked(left, source(0, true, false)));
        assertTrue(linked(source(12, false, true), source(14, false, false)));
    }
}
