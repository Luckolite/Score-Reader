// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PedalPerformanceTest {
    private static final ScoreMeterMap METER = new ScoreMeterMap(4, List.of());

    private static ScoreExpressiveEvent event(
            String id, boolean down, int measure, double beat, ScoreAnchor end) {
        return new ScoreExpressiveEvent(
                id,
                down ? ScoreExpressiveEvent.Kind.PEDAL_DOWN : ScoreExpressiveEvent.Kind.PEDAL_UP,
                Optional.of(new ScoreAnchor(measure, beat)),
                Optional.ofNullable(end),
                ScoreExpressiveEvent.Scope.PART,
                1,
                2,
                Optional.empty(),
                ScoreExpressiveEvent.Strength.UNSPECIFIED,
                "",
                List.of(new ScoreExpressiveEvent.Evidence("synthetic-pedal", 0, .5f, 1, 2, "")));
    }

    private static PedalPerformance.Span span(double start, double end) {
        return new PedalPerformance.Span("pedal", start, end, 1, 2);
    }

    @Test public void omittedPagesCannotSupplyPedalReleases() {
        var first = List.of(event("a", true, 0, 2, null));
        var second = List.of(event("b", false, 2, 0, null));
        var local = List.of(event("c", true, 2, 1, null), event("d", false, 3, 2, null));
        var pages = List.of(first, second, local);
        var all = pages.stream().flatMap(List::stream).toList();
        var normal = PedalPerformance.withinSections(all, 3, pages::get, i -> true);
        assertEquals(2, PedalPerformance.resolve(normal, METER, 4).spans().size());
        var gap = PedalPerformance.withinSections(all, 3, pages::get, i -> i != 1);
        assertEquals(List.of(new PedalPerformance.Span("c", 9, 14, 1, 2)),
                PedalPerformance.resolve(gap, METER, 4).spans());
        var after = PedalPerformance.withinSections(all, 3, pages::get, i -> i != 2);
        assertEquals(2, PedalPerformance.resolve(after, METER, 4).spans().size());
        assertEquals(ScoreExpressiveEvent.Scope.PART, first.get(0).scope());
        assertTrue(PedalPerformance.withinSections(all, 3, i -> second, i -> false).isEmpty());
    }

    @Test
    public void resolvedPairKeepsFiniteReleaseAndDiagnosticsEmpty() {
        var result =
                PedalPerformance.resolve(
                        List.of(
                                event("down", true, 0, 2, new ScoreAnchor(1, 0)),
                                event("up", false, 1, 0, null)),
                        METER,
                        2);
        assertTrue(result.diagnostics().isEmpty());
        assertEquals(List.of(new PedalPerformance.Span("down", 2, 4, 1, 2)), result.spans());
    }

    @Test
    public void missingOrConflictingReleaseCannotSustainForever() {
        assertTrue(
                PedalPerformance.resolve(List.of(event("down", true, 0, 2, null)), METER, 2)
                        .spans()
                        .isEmpty());
        var result =
                PedalPerformance.resolve(
                        List.of(
                                event("down", true, 0, 2, new ScoreAnchor(1, 0)),
                                event("up", false, 1, 1, null)),
                        METER,
                        2);
        assertTrue(result.spans().isEmpty());
        assertEquals(1, result.diagnostics().size());
    }

    @Test
    public void sharedBoundaryProducesReleaseBeforeRedepress() {
        var controls = PedalPerformance.controls(List.of(span(2, 4), span(4, 8)));
        assertEquals(
                List.of(127, 0, 127, 0),
                controls.stream().map(PedalPerformance.Control::value).toList());
        assertEquals(4, controls.get(1).beat(), 0);
        assertEquals(4, controls.get(2).beat(), 0);
        var events =
                List.of(
                        event("second-down", true, 1, 0, new ScoreAnchor(2, 0)),
                        event("first-up", false, 1, 0, null),
                        event("first-down", true, 0, 2, new ScoreAnchor(1, 0)),
                        event("second-up", false, 2, 0, null));
        assertEquals(2, PedalPerformance.resolve(events, METER, 2).spans().size());
    }

    @Test
    public void releaseGatesDoNotChangeTheWrittenClockOrOtherPart() {
        var spans = List.of(span(2, 4));
        assertEquals(4, PedalPerformance.releaseBeat(3, 2, spans), 0);
        assertEquals(1, PedalPerformance.releaseBeat(1, 2, spans), 0);
        assertEquals(2, PedalPerformance.releaseBeat(2, 2, spans), 0);
        assertEquals(5, PedalPerformance.releaseBeat(5, 2, spans), 0);
        assertEquals(3, PedalPerformance.releaseBeat(3, 1, spans), 0);
        assertEquals(
                4,
                PedalPerformance.releaseBeat(4, 2, List.of(span(2, 4), span(4, 8))),
                0); // endpoint belongs to prior release
    }

    @Test
    public void contiguousBarsDoNotReleaseAndRepressOneRail() {
        var plan = ScoreNavigationPlan.create(3, List.of(), METER);
        var result = PedalPerformance.project(List.of(span(2, 10)), plan, METER);
        assertEquals(1, result.size());
        assertEquals(2, result.get(0).startBeat(), 0);
        assertEquals(10, result.get(0).endBeat(), 0);
    }

    @Test
    public void repeatedRegionHasFiniteIndependentPedalOccurrences() {
        var plan =
                ScoreNavigationPlan.create(
                        2,
                        List.of(
                                new ScorePlaybackDirection(
                                        0, ScorePlaybackDirection.Kind.REPEAT_START),
                                new ScorePlaybackDirection(
                                        2, ScorePlaybackDirection.Kind.REPEAT_END)),
                        METER);
        assertEquals(List.of(0, 1, 0, 1), plan.sourceMeasures());
        var result = PedalPerformance.project(List.of(span(2, 8)), plan, METER);
        assertEquals(2, result.size());
        assertEquals(2, result.get(0).startBeat(), 0);
        assertEquals(8, result.get(0).endBeat(), 0);
        assertEquals(10, result.get(1).startBeat(), 0);
        assertEquals(16, result.get(1).endBeat(), 0);
    }

    @Test
    public void jumpInsideHeldRegionRestoresStateAndCutsOutgoingResonance() {
        var plan =
                ScoreNavigationPlan.create(
                        3,
                        List.of(
                                new ScorePlaybackDirection(
                                        1, ScorePlaybackDirection.Kind.REPEAT_START),
                                new ScorePlaybackDirection(
                                        2, ScorePlaybackDirection.Kind.REPEAT_END)),
                        METER);
        assertEquals(List.of(0, 1, 1, 2), plan.sourceMeasures());
        var result = PedalPerformance.project(List.of(span(2, 10)), plan, METER);
        assertEquals(2, result.size());
        assertEquals(2, result.get(0).startBeat(), 0);
        assertEquals(8, result.get(0).endBeat(), 0);
        assertEquals(8, result.get(1).startBeat(), 0);
        assertEquals(14, result.get(1).endBeat(), 0);
    }

    @Test
    public void controlsAtTerminalExtentReleasePedal() {
        var result =
                PedalPerformance.project(
                        List.of(span(2, 8)),
                        ScoreNavigationPlan.create(2, List.of(), METER),
                        METER);
        assertEquals(8, PedalPerformance.controls(result).get(1).beat(), 0);
        try {
            PedalPerformance.project(
                    List.of(span(2, 9)), ScoreNavigationPlan.create(2, List.of(), METER), METER);
            fail();
        } catch (IllegalArgumentException expected) {
        }
    }

    @Test
    public void conflictingDownsDoNotChooseTheLastInputAsAuthority() {
        var result =
                PedalPerformance.resolve(
                        List.of(
                                event("a", true, 0, 1, null),
                                event("b", true, 0, 2, null),
                                event("up", false, 1, 0, null)),
                        METER,
                        2);
        assertTrue(result.spans().isEmpty());
        assertFalse(result.diagnostics().isEmpty());
    }

    private static ScoreExpressiveEvent expanded(boolean down, int m, int lane, int inkLane) {
        var e = event("expanded", down, m, 1, null);
        return new ScoreExpressiveEvent(e.eventId(), e.kind(), e.start(), e.end(), e.scope(), lane, 3,
                e.targetEventId(), e.strength(), e.qualifierText(),
                List.of(new ScoreExpressiveEvent.Evidence("synthetic-pedal", 0, .5f, inkLane, 3, "")));
    }

    @Test public void pedalsFollowProvedPianoThroughEntranceAndExit() {
        var a = event("down", true, 0, 2, null);
        var b = expanded(false, 1, 2, 2);
        var c = expanded(true, 2, 1, 1);
        var d = event("up", false, 3, 0, null);
        int[] counts = {2, 3, 3, 2};
        assertTrue(PedalPerformance.resolve(List.of(a, b), METER, 4).spans().isEmpty());
        var result = PedalPerformance.resolve(List.of(a, b, c, d), METER, 4, counts);
        assertTrue(result.diagnostics().isEmpty());
        assertEquals(List.of(new PedalPerformance.Span("down", 2, 5, 2, 3, 1),
                new PedalPerformance.Span("expanded", 9, 12, 1, 3, 1)), result.spans());
        assertEquals(2, a.staffCount());
        assertEquals(1, a.staffIndex());
        for (var bad : List.of(expanded(false, 1, 0, 0), expanded(false, 1, 2, 1), expanded(false, 3, 2, 2)))
            assertTrue(PedalPerformance.resolve(List.of(a, bad), METER, 4, counts).spans().isEmpty());
    }
}
