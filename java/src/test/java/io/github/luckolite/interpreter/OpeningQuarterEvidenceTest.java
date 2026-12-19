// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import org.junit.Test;

public final class OpeningQuarterEvidenceTest {
    @Test
    public void requiresIndependentOverflowOnBothStaves() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var readings = java.util.List.of(new ScoreMeterChange(0, 1, 4), new ScoreMeterChange(1, 8, 8));
        for (int i = 0; i < 6; i++)
            notes.add(new ScoreNoteEvent(0, .1f + .12f * i, 4, 0, 2, .3f, false, 0, 1));
        for (int i = 0; i < 8; i++) {
            float x = .1f + .1f * i;
            notes.add(new ScoreNoteEvent(1, x, 4, 0, 2, .3f, false, 0, 1));
            if (i % 2 == 0) {
                notes.add(new ScoreNoteEvent(1, x, 2, 1, 2, .6f, false, 0, 1));
                notes.add(new ScoreNoteEvent(1, x + .005f, 4, 1, 2, .6f, false, 0, 1));
            }
        }
        assertEquals(readings, OpeningQuarterEvidence.filter(readings, notes));
        for (int i = 1; i < 8; i += 2)
            notes.add(new ScoreNoteEvent(1, .1f + .1f * i, 2, 1, 2, .6f, false, 0, 1));
        notes.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        assertEquals(readings.subList(1, 2), OpeningQuarterEvidence.filter(readings, notes));
        notes.removeIf(n -> n.measureIndex() == 0 && n.positionInMeasure() > .3f);
        assertEquals(readings, OpeningQuarterEvidence.filter(readings, notes));
    }
}

