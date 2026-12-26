// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.Test;
import static org.junit.Assert.*;
import static io.github.luckolite.interpreter.ScorePlaybackDirection.Kind.*;

public final class NavigationRouteCorroborationTest {
    @Test public void conflictingVoltaClaimsDoNotQualifyAPerformance() {
        for (var contrary : List.of(ending(2, 3, "other", List.of(2)),
                ending(2, 4, "other", List.of(1)))) {
            var marks = withVoltas();
            marks.add(contrary);
            assertDiagnostic(traverse(marks), "CONFLICTING_ENDING");
            java.util.Collections.reverse(marks);
            assertDiagnostic(traverse(marks), "CONFLICTING_ENDING");
        }
    }

    @Test public void equivalentVoltaAliasesAndConsecutiveEndingsStillPlay() {
        var marks = withVoltas();
        // A canonical endpoint at the next bar is the same as four beats into the preceding one.
        marks.add(mark(2, ENDING, "duplicate", "r", List.of(1), new ScoreAnchor(2, 4), 0));
        var base = traverse(withVoltas());
        var duplicated = traverse(marks);
        assertTrue(base.performanceQualified());
        assertTrue(duplicated.performanceQualified());
        assertEquals(base.sourceMeasures(), duplicated.sourceMeasures());
    }

    @Test public void alFineRequiresAnActuallyReachedFine() {
        for (var marks : List.of(List.of(new ScorePlaybackDirection(4, DA_CAPO_AL_FINE)),
                returnFromVolta(FINE, DA_CAPO_AL_FINE))) {
            assertDiagnostic(traverse(marks), "UNREACHED_FINE");
        }
    }

    @Test public void aCodaTriggerExistsButTheReturnVoltaMakesItUnreachable() {
        var unreachable = returnFromVolta(TO_CODA, DA_CAPO_AL_CODA);
        unreachable.add(new ScorePlaybackDirection(5, CODA));
        assertDiagnostic(traverse(unreachable), "UNREACHED_CODA_TRIGGER");
    }

    @Test public void reachableWaypointControlsPreserveQualifiedRoutes() {
        var fine = traverse(List.of(new ScorePlaybackDirection(2, FINE),
                new ScorePlaybackDirection(4, DA_CAPO_AL_FINE)));
        assertTrue(fine.performanceQualified());
        assertEquals(List.of(0, 1, 2, 3, 0, 1), fine.sourceMeasures());
        var coda = traverse(List.of(new ScorePlaybackDirection(2, TO_CODA),
                new ScorePlaybackDirection(4, DA_CAPO_AL_CODA), new ScorePlaybackDirection(5, CODA)));
        assertTrue(coda.performanceQualified());
        assertEquals(List.of(0, 1, 2, 3, 0, 1, 5), coda.sourceMeasures());
    }

    private static void assertDiagnostic(ScoreNavigationTraversal.Result result, String code) {
        assertTrue(result.complete());
        assertFalse(result.diagnostics().toString(), result.performanceQualified());
        assertTrue(result.diagnostics().toString(), result.diagnostics().stream().anyMatch(d -> d.code().equals(code)));
    }

    private static ScoreNavigationTraversal.Result traverse(List<ScorePlaybackDirection> marks) {
        return ScoreNavigationTraversal.traverse(6, new ScoreMeterMap(4, List.of()), marks);
    }

    private static ArrayList<ScorePlaybackDirection> withVoltas() {
        return new ArrayList<>(List.of(mark(0, REPEAT_START, "start", "r", List.of(), null, 0),
                ending(2, 3, "first", List.of(1)), mark(3, REPEAT_END, "end", "r", List.of(), null, 0),
                ending(3, 4, "second", List.of(2))));
    }

    private static ArrayList<ScorePlaybackDirection> returnFromVolta(
            ScorePlaybackDirection.Kind waypoint, ScorePlaybackDirection.Kind jump) {
        var result = withVoltas();
        result.add(mark(2, waypoint, "waypoint", "", List.of(), null, 2));
        result.add(new ScorePlaybackDirection(4, jump));
        return result;
    }

    private static ScorePlaybackDirection ending(int from, int to, String id, List<Integer> passes) {
        return mark(from, ENDING, id, "r", passes, new ScoreAnchor(to, 0), 0);
    }

    private static ScorePlaybackDirection mark(int bar, ScorePlaybackDirection.Kind kind,
            String id, String group, List<Integer> passes, ScoreAnchor end, double offset) {
        return new ScorePlaybackDirection(bar, kind, new ScorePlaybackDirection.Details(
                offset, id, "", "", group, 2, passes, Optional.ofNullable(end),
                ScorePlaybackDirection.AfterJumpRepeats.DEFAULT, "", List.of()));
    }
}
