// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ScoreStaffLaneTest {
    @Test public void largeStaffDynamicsAndExistingPackedPlaybackLanesAreValid() {
        var dynamic = new ScoreDynamicChange(0, .1f, 10, 11, 0, .9f, -3, 1);
        assertEquals(11, dynamic.staffCount());
        assertEquals(10, dynamic.staffIndex());
        assertEquals(5, dynamic.offset(5).measureIndex());
        assertThrows(IllegalArgumentException.class, () -> new ScoreDynamicChange(0, .1f, 11, 11, 0, .9f, -3, 1));
        assertEquals(186, new ScoreGainProjection.Curve("eleven", 11 * 16 + 10, 0, 1, -7, -3).lane());
        assertEquals(271, new ScoreGainProjection.Curve("sixteen", 16 * 16 + 15, 0, 1, -7, -3).lane());
        assertThrows(IllegalArgumentException.class, () -> new ScoreGainProjection.Curve("outside", 17 * 16, 0, 1, -7, -3));
    }

    @Test public void largeStaffGeometryAndMeterKeepDistinctTopologyEvenWhenLegacyPackedKeysCollide() {
        var first = new ScoreStaffLane(17, 16);
        var second = new ScoreStaffLane(18, 0);
        assertEquals(first.hashCode(), second.hashCode());
        assertNotEquals(first, second);
        var notes = List.of(note(17, 16, .25f, 1), note(18, 0, .75f, 2));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(65, 135, 17, 0, 1),
                new PlayingTechniqueDetector.Staff(265, 335, 17, 0, 1));
        var aligned = ScoreDynamicsDetector.alignStaffs(staffs, notes, 400);
        assertEquals(17, aligned.get(0).count());
        assertEquals(16, aligned.get(0).index());
        assertEquals(18, aligned.get(1).count());
        assertEquals(0, aligned.get(1).index());
        var totals = WrittenMeterLaneEvidence.reliableLaneTotals(notes, 0).stream().sorted().toList();
        assertEquals(List.of(1.0, 2.0), totals);
    }

    private static ScoreNoteEvent note(int count, int index, float y, float duration) {
        return new ScoreNoteEvent(0, .2f, 2, index, count, y, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration);
    }
}
