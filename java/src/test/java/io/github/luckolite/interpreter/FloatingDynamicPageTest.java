// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

public class FloatingDynamicPageTest {
    @Test public void repeatedSilentStaffLevelsRetainDistinctBindingsAfterJoin() {
        var word = new PlayingTechniqueDetector.Word("ff", .4f, .2f, .6f, .28f);
        for (boolean shared : new boolean[]{false, true}) {
            int lane = shared ? 0 : 1;
            var staff = new PlayingTechniqueDetector.Staff(.1f, .3f, .05f, lane, 2);
            var mark = ScoreDynamicContinuation.floatingLevelEvidence(word, staff, 0, .5f, shared);
            var first = ScoreDynamicContinuation.offsetEvidence(mark, 0, 0);
            var next = ScoreDynamicContinuation.offsetEvidence(mark, 4, 1);
            assertNotEquals(first.eventId(), next.eventId());
            assertEquals(first.eventId().replaceFirst(":0:", ":4:"), next.eventId());
            assertEquals(next.eventId(), next.targetEventId().orElseThrow());
            assertEquals(1, next.evidence().get(0).pageIndex());
            assertEquals(lane, next.staffIndex());
        }
    }

    @Test public void courtesyRemovalKeepsThePrintedLevelBoundBeforeAndAfterTheCut() {
        var word = new PlayingTechniqueDetector.Word("ff", .4f, .2f, .6f, .28f);
        var bars = List.of(new MeasureRegion(.1f, .3f, .1f, .4f),
                new MeasureRegion(.3f, .5f, .1f, .4f), new MeasureRegion(.5f, .8f, .1f, .4f));
        for (boolean shared : new boolean[]{false, true}) {
            int lane = shared ? 0 : 1;
            var staff = new PlayingTechniqueDetector.Staff(.1f, .3f, .05f, lane, 2);
            for (int measure : new int[]{0, 2}) {
                var mark = ScoreDynamicContinuation.floatingLevelEvidence(word, staff, measure, .5f, shared);
                var level = new ScoreDynamicChange(measure, .5f, lane, 2, measure, .5f, 6, 0, shared, false);
                var page = new ScorePageInterpretation(bars, List.of(), 1,
                        List.of(), List.of(), List.of(),
                        List.of(), List.of(), List.of(level),
                        List.of(), List.of(mark));
                // A bar that itself carries the level must never be selected as empty.
                org.junit.Assert.assertTrue(CourtesyTailOwnership.hasTimedOwners(page, measure, false));
                var trimmed = CourtesyMeasureRemap.remove(page, 1);
                int expected = measure == 0 ? 0 : 1;
                assertEquals(expected, trimmed.dynamicChanges().get(0).measureIndex());
                var corrected = ScoreDynamicContinuation.floatingLevelEvidence(word, staff, expected, .5f, shared);
                assertEquals(corrected, trimmed.expressiveEvents().get(0));
                var later = ScoreDynamicContinuation.offsetEvidence(trimmed.expressiveEvents().get(0), 4, 1);
                assertEquals(ScoreDynamicContinuation.floatingLevelEvidence(word, staff, expected + 4, .5f, shared)
                        .eventId(), later.eventId());
                assertEquals(later.eventId(), later.targetEventId().orElseThrow());
            }
        }
    }
}
