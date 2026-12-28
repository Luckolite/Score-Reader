// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Map;
import org.junit.Test;

public class BoundaryTieReassemblyTest {
    static ScoreNoteEvent edge(int bar, int flags) {
        return new ScoreNoteEvent(bar, .5f, 2, 0, 1, .5f, false, 0, 0, 1, 1)
                .withClef(30).withBoundaryTies(flags);
    }

    @Test public void slicedOpeningDoesNotCarryAStaleConnection() {
        var stale = edge(0, 10).withIncomingTie(1);
        var result = ScoreBoundaryTies.resolve(List.of(stale, edge(1, 2)), List.of(), List.of(1));
        assertEquals(edge(0, 10), result.get(0));
        assertTrue(result.get(1).tiedFromPrevious());
        assertTrue(stale.tiedFromPrevious());
    }

    @Test public void skippedPageInvalidatesAnOldConnection() {
        var stale = edge(1, 2).withIncomingTie(1);
        var result = ScoreBoundaryTies.resolve(List.of(edge(0, 8), stale), List.of(), List.of());
        assertEquals(edge(1, 2), result.get(1));
    }

    @Test public void aNewPredecessorMustAgreeWithThePrintedAccidental() {
        var stale = edge(1, 2).withIncomingTie(1);
        var result = ScoreBoundaryTies.resolve(
                List.of(edge(0, 8).withWrittenAccidental(0), stale), List.of(), List.of(1));
        assertEquals(edge(1, 2), result.get(1));
    }

    @Test public void aNewTranspositionCanDisagreeWithWrittenUnison() {
        var stale = edge(1, 2).withIncomingTie(1);
        var result = ScoreBoundaryTies.resolve(
                List.of(edge(0, 8), stale), List.of(), List.of(1), Map.of(0, 69, 1, 67));
        assertEquals(edge(1, 2), result.get(1));
    }

    @Test public void ordinaryLocalTiesAndValidPageEdgesSurviveReassembly() {
        var notes = List.of(edge(0, 8), edge(1, 2).withIncomingTie(1), edge(2, 8).withIncomingTie(1));
        assertEquals(notes, ScoreBoundaryTies.resolve(notes, List.of(), List.of(1)));
    }

    @Test public void matchingShouldersRequireTheSameBracedHand() {
        var bounds = List.of(.1f, .9f, .1f, .3f);
        var braces = List.of(new MixedStaffBrace.SystemPair(0, 1, 2, bounds, bounds),
                new MixedStaffBrace.SystemPair(1, 1, 3, bounds, bounds));
        var earlier = new ScoreNoteEvent(0, .8f, 2, 0, 2, .2f, false, 0, 0, 1, 1)
                .withClef(30).withBoundaryTies(8);
        var piano = new ScoreNoteEvent(1, .12f, 2, 1, 3, .2f, false, 0, 0, 1, 1)
                .withClef(30).withBoundaryTies(2);
        var singer = new ScoreNoteEvent(1, .12f, 2, 0, 3, .2f, false, 0, 0, 1, 1)
                .withClef(30).withBoundaryTies(2);
        var seam = Map.of(1, braces);
        var notes = List.of(earlier, piano, singer);
        var result = ScoreBoundaryTies.resolve(notes, List.of(), List.of(1), null, java.util.Set.of(), seam);
        assertTrue(result.get(1).tiedFromPrevious());
        assertFalse(result.get(2).tiedFromPrevious());
        assertEquals(notes, ScoreBoundaryTies.resolve(notes, List.of(), List.of(1)));
        assertEquals(notes, ScoreBoundaryTies.resolve(
                notes, List.of(), List.of(1), null, java.util.Set.of(0), seam));
    }
}
