// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

public class PageOriginConsistencyTest {
    static ScorePageInterpretation bound(ScorePageInterpretation page, int index, int total, String digest) {
        var origin = new ScoreClockContextSource.Origin(
                digest.repeat(64), index, total, 200, 100, "b".repeat(64), "");
        var empty = page.clockContextSource();
        var source = new ScoreClockContextSource(origin, empty.noteCount(), empty.measureCount(),
                empty.restCount(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), empty.missing());
        return page.withClockContextSource(source);
    }

    private static ScorePageInterpretation page() {
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .8f, .2f, .4f)), List.of(), 1);
    }

    @Test public void compactedPageSelectionCannotHideAnOriginGap() {
        var a = bound(page(), 2, 8, "a");
        for (int index : List.of(1, 2, 4)) {
            var pages = List.of(a, bound(page(), index, 8, "a"));
            assertFalse(ScorePageTimeline.physicalAdjacency(pages, List.of(0, 1)).test(1));
        }
    }

    @Test public void incompatibleDocumentLengthsCannotAuthorizeAJoin() {
        var pages = List.of(bound(page(), 2, 8, "a"), bound(page(), 3, 9, "a"));
        assertFalse(ScorePageTimeline.physicalAdjacency(pages, null).test(1));
        assertFalse(ScorePageTimeline.physicalAdjacency(pages, List.of(0, 1)).test(1));
    }

    @Test public void sourceAndSelectionMustBothAllowTheJoin() {
        var pages = List.of(bound(page(), 2, 8, "a"), bound(page(), 3, 8, "a"));
        assertTrue(ScorePageTimeline.physicalAdjacency(pages, List.of(0, 1)).test(1));
        assertTrue(ScorePageTimeline.physicalAdjacency(pages, null).test(1));
        assertFalse(ScorePageTimeline.physicalAdjacency(pages, List.of(0, 2)).test(1));
        assertFalse(ScorePageTimeline.physicalAdjacency(
                List.of(pages.get(0), bound(page(), 3, 8, "c")), List.of(0, 1)).test(1));
    }

    @Test public void legacyPagesStillUseAvailableOrdinals() {
        var pages = List.of(page(), page());
        assertTrue(ScorePageTimeline.physicalAdjacency(pages, null).test(1));
        assertTrue(ScorePageTimeline.physicalAdjacency(pages, List.of(3, 4)).test(1));
        assertFalse(ScorePageTimeline.physicalAdjacency(pages, List.of(3, 5)).test(1));
    }
}
