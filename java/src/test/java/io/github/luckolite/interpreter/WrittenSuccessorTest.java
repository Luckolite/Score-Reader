// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public final class WrittenSuccessorTest {
    private static ScorePageInterpretation page(int first, boolean pickup, boolean outgoing, boolean word) {
        var bars = List.of(new MeasureRegion(.1f, .45f, .2f, .7f), new MeasureRegion(.5f, .9f, .2f, .7f));
        var notes = List.of(new ScoreNoteEvent(0, .2f, 0, 0, 1, .4f, false, 1, 0, 2, 2),
                new ScoreNoteEvent(1, .2f, 0, 0, 1, .4f, false, 1, 0, 2, 2));
        int physical = outgoing ? 0 : 1;
        var mark = outgoing ? new ScoreDynamicChange(1, .2f, 0, 1, 1, 1, 0, 1)
                : word ? new ScoreDynamicChange(1, 0, 0, 1, 1, 0, 6, 0)
                : new ScoreDynamicChange(0, 0, 0, 1, 1, .5f, 0, 1);
        var events = new ArrayList<ScoreExpressiveEvent>();
        if (!word) ScoreDynamicContinuation.addHairpinEdge(events, mark, !outgoing, 1, outgoing ? .9f : .1f);
        if (word && outgoing) events.add(ScoreDynamicContinuation.evidence(mark, "cresc.", .26f));
        var arc = new ScoreSlurSpan.ArcEvidence(physical, outgoing ? .6f : .1f, .4f,
                outgoing ? .9f : .4f, .42f);
        events.add(PrintedPageSlurContinuation.evidence(physical, outgoing ? 1 : 0,
                0, 1, false, outgoing, outgoing ? -5 : -3, arc));
        return new ScorePageInterpretation(bars, notes, first, List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(mark), List.of(), events)
                .withSlurSource(new ScoreSlurSource(List.of(), List.of(
                        Optional.of(new ScoreSlurPages.Anchor(physical, 0)),
                        Optional.of(new ScoreSlurPages.Anchor(physical, 1)))))
                .withOpeningPickup(pickup);
    }

    @Test public void pickupSpansCrossOnlyTheExpectedWrittenNumber() {
        for (int first : new int[] {0, 1}) for (boolean word : new boolean[] {false, true}) {
            var left = page(first, true, true, word);
            for (int start : new int[] {2, 3, 17}) {
                var right = page(start, false, false, word);
                var pages = List.of(left, right);
                var dynamics = ScoreDynamicContinuation.join(pages);
                assertEquals(start == 2, dynamics.get(0).endMeasureIndex() == 3);
                assertEquals(start == 2, !ScoreSlurSource.joinInterpreted(pages).candidates().isEmpty());
                assertEquals(1, ScoreDynamicContinuation.join(pages, i -> false).get(0).endMeasureIndex());
            }
        }
    }

    @Test public void unknownNumbersDoNotInventSlurEvidenceOrBridgeAProvedRestart() {
        var left = page(0, false, true, true);
        var unnumbered = page(0, false, false, true);
        assertTrue(ScorePageTimeline.writtenSuccessor(left, unnumbered, false));
        assertFalse(ScorePageTimeline.writtenSuccessor(left, unnumbered, true));
        assertFalse(ScorePageTimeline.writtenSuccessor(left, unnumbered.withOpeningPickup(true), false));
        assertFalse(ScorePageTimeline.writtenSuccessor(page(12, false, true, true),
                page(15, false, false, true), false));
    }

    @Test public void arrangementStartWinsOverPickupOrMissingNumbers() {
        var opening = page(1, false, false, true);
        var unknown = page(0, false, true, true);
        assertFalse(ScorePageTimeline.writtenSuccessor(unknown, opening, false));
        for (int first : new int[] {0, 1}) {
            var pickup = new ScorePageInterpretation(
                    unknown.measures().subList(0, 1), List.of(), first).withOpeningPickup(true);
            assertFalse(ScorePageTimeline.writtenSuccessor(pickup, opening, false));
            assertFalse(ScorePageTimeline.writtenSuccessor(pickup, opening, true));
        }
    }
}
