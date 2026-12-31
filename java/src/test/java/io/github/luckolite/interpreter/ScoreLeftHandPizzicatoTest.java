// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

public class ScoreLeftHandPizzicatoTest {
    private static final ScoreNoteEvent LOW = note(-2), HIGH = note(7);
    private static final ScoreExpressiveEvent PLUS = ScoreLeftHandPizzicato.mark(LOW, .3f);

    private static ScoreNoteEvent note(int step) {
        return new ScoreNoteEvent(0, .3f, step, 0, 1, .6f - step * .01f, false,
                0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0, 0, 30);
    }

    @Test public void sameAttackDoesNotPluckTheBowedVoice() {
        var chord = List.of(HIGH, LOW);
        assertEquals(Set.of(LOW), ScoreLeftHandPizzicato.owners(List.of(PLUS), chord));
        assertEquals(-1, ScoreLeftHandPizzicato.owner(PLUS, List.of(LOW, LOW)));
        assertEquals(-1, ScoreLeftHandPizzicato.owner(PLUS, List.of(HIGH)));
        assertTrue(ScoreLeftHandPizzicato.resolveFinalAttack(
                PLUS, chord, 0, 0, new long[]{0, 1920}, 480).isEmpty());
        assertEquals(new ScoreAnchor(0, 1), ScoreLeftHandPizzicato.resolveFinalAttack(
                PLUS, chord, 1, 480, new long[]{0, 1920}, 480).orElseThrow());
    }

    @Test public void noteTargetSurvivesJoiningAndSplittingPages() {
        var shifted = ScoreDynamicContinuation.offsetEvidence(PLUS, 4, 2);
        assertEquals(2, shifted.evidence().get(0).pageIndex());
        assertEquals(4, ScoreLeftHandPizzicato.targetMeasure(shifted).orElseThrow());
        var rows = List.of(shifted);
        assertTrue(ScorePageLayout.expressionsStartingOnPage(rows, 0, 4, false).isEmpty());
        var local = ScorePageLayout.expressionsStartingOnPage(rows, 4, 5, true);
        assertEquals(Set.of(LOW), ScoreLeftHandPizzicato.owners(local, List.of(HIGH, LOW)));
    }

    @Test public void repeatKeepsOneExactOwnerOnEachPass() {
        var bar = new MeasureRegion(0, 1, 0, 1);
        var score = new ScorePageInterpretation(List.of(bar), List.of(HIGH, LOW), 1,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of())
                .withExpressiveEvents(List.of(PLUS));
        var plan = ScoreNavigationPlan.create(1, List.of(
                new ScorePlaybackDirection(0, ScorePlaybackDirection.Kind.REPEAT_START),
                new ScorePlaybackDirection(1, ScorePlaybackDirection.Kind.REPEAT_END)));
        var repeated = ScoreNavigationProjection.project(score, plan,
                new ScoreNavigationProjection.Defaults(0, 96, 4, 4));
        assertEquals(4, repeated.notes().size());
        var plucked = ScoreLeftHandPizzicato.owners(repeated.expressiveEvents(), repeated.notes());
        assertEquals(2, plucked.size());
        for (var note : plucked) assertEquals(LOW.staffStep(), note.staffStep());
    }

    @Test public void pageOffsetPreservesNonNoteExpressionGeometry() {
        var source = PairedDynamicWedges.SOURCE;
        var wedge = new ScoreExpressiveEvent(source + ":2:0", ScoreExpressiveEvent.Kind.CRESCENDO,
                java.util.Optional.empty(), java.util.Optional.empty(), ScoreExpressiveEvent.Scope.UNRESOLVED,
                0, 1, java.util.Optional.empty(), ScoreExpressiveEvent.Strength.UNSPECIFIED, "2:0.1:0.6:0:1",
                List.of(new ScoreExpressiveEvent.Evidence(source, 0, .1f, 0, 1, "")));
        assertEquals("5:0.1:0.6:0:1", wedge.offset(3).qualifierText());
        assertTrue(ScoreLeftHandPizzicato.owners(List.of(wedge), List.of(LOW)).isEmpty());
    }
}
