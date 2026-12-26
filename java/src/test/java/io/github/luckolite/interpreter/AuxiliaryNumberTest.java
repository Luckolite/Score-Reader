// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.ScoreExpressiveEvent.*;
import static org.junit.Assert.assertEquals;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public final class AuxiliaryNumberTest {
    private static ScorePageInterpretation page(int index, int first, boolean pickup) {
        return page(index, first, pickup, 2);
    }

    private static ScorePageInterpretation page(int index, int first, boolean pickup, int count) {
        var bars = List.of(new MeasureRegion(.1f, .9f, .1f, .3f),
                new MeasureRegion(.1f, .9f, .5f, .8f)).subList(0, count);
        var origin = new ScoreClockContextSource.Origin("a".repeat(64), index, 4, 200, 100, "b".repeat(64), "");
        var missing = ScoreClockContextSource.unavailable(0, count, 0);
        var clock = new ScoreClockContextSource(origin, 0, count, 0, List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(), missing.missing());
        var events = new ArrayList<ScoreExpressiveEvent>();
        String source = index == 0 ? PrintedStaffSecondPass.SOURCE : PrintedStaffSecondPass.OPENING;
        for (int lane = 0; lane < 2; lane++)
            events.add(new ScoreExpressiveEvent(source + ":" + index + ":0:" + lane, Kind.UNRESOLVED_DIRECTION,
                    Optional.of(new ScoreAnchor(0, 0)), Optional.of(new ScoreAnchor(count, 0)),
                    Scope.VOICE, lane, 3, Optional.empty(), Strength.UNSPECIFIED, "",
                    List.of(new Evidence(source, index, .25f, lane, 3, index == 0 ? "2nd time only" : ""))));
        return new ScorePageInterpretation(bars, List.of(), first).withClockContextSource(clock)
                .withOpeningPickup(pickup).withExpressiveEvents(events);
    }

    private static int linked(ScorePageInterpretation left, int index, int first) {
        return PrintedStaffSecondPass.continued(left, page(index, first, false)).size();
    }

    @Test public void authenticatedPickupIsWrittenZero() {
        for (int first : new int[] {0, 1}) {
            var left = page(0, first, true);
            assertEquals(2, linked(left, 1, 2));
            assertEquals(0, linked(left, 1, 3));
            assertEquals(0, linked(left, 1, 0));
            assertEquals(0, linked(left, 2, 2));
        }
    }

    @Test public void pickupAloneCannotMuteANewArrangement() {
        for (int first : new int[] {0, 1})
            assertEquals(0, linked(page(0, first, true, 1), 1, 1));
    }

    @Test public void missingNumbersDoNotAuthorizeMuting() {
        assertEquals(0, linked(page(0, 0, false), 1, 2));
        assertEquals(0, linked(page(0, 12, false), 1, 0));
        assertEquals(2, linked(page(0, 12, false), 1, 14));
        assertEquals(0, linked(page(0, 12, false), 1, 1));
    }
}
