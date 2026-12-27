// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsemblePedalTest {
    private static ScoreExpressiveEvent label(int staff, int measure, String name) {
        String source = "printed-staff-label";
        return new ScoreExpressiveEvent(name + measure, ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION,
                Optional.of(new ScoreAnchor(measure, 0)), Optional.empty(), ScoreExpressiveEvent.Scope.PART,
                staff, 3, Optional.empty(), ScoreExpressiveEvent.Strength.UNSPECIFIED, source,
                List.of(new ScoreExpressiveEvent.Evidence(source, 0, .1f, staff, 3, name)));
    }

    private static List<PedalPerformance.Span> scoped(String first, String later) {
        var names = List.of(label(0, 0, first), label(1, 0, "Piano"), label(0, 2, later));
        var notes = List.of(new ScoreNoteEvent(0, .2f, 2, 0, 3),
                new ScoreNoteEvent(0, .2f, 2, 1, 3), new ScoreNoteEvent(0, .2f, 2, 2, 3));
        return PedalPerformance.scopedSpans(
                List.of(new PedalPerformance.Span("pedal", 2, 14, 2, 3)), names, notes);
    }

    @Test public void stablePairSurvivesTheReleaseAndRedepressAtARepeat() {
        var meter = new ScoreMeterMap(4, List.of());
        var plan = ScoreNavigationPlan.create(4, List.of(
                new ScorePlaybackDirection(1, ScorePlaybackDirection.Kind.REPEAT_START),
                new ScorePlaybackDirection(3, ScorePlaybackDirection.Kind.REPEAT_END)), meter);
        var result = PedalPerformance.project(scoped("Flute", "Flute"), plan, meter);
        assertEquals(List.of(2., 12.), result.stream().map(PedalPerformance.Span::startBeat).toList());
        assertEquals(List.of(12., 22.), result.stream().map(PedalPerformance.Span::endBeat).toList());
        assertTrue(result.stream().allMatch(span -> span.pianoUpperStaff() == 1));
    }

    @Test public void changedAndSharedOwnersKeepTheDefaultScope() {
        assertEquals(-1, scoped("Flute", "Cello").get(0).pianoUpperStaff());
        assertEquals(-1, scoped("Flute / Piano", "Flute / Piano").get(0).pianoUpperStaff());
        assertEquals(-1, scoped("Piano", "Piano").get(0).pianoUpperStaff());
    }
}
