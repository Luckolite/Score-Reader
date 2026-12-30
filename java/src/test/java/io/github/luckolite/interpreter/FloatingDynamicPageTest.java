// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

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
}
