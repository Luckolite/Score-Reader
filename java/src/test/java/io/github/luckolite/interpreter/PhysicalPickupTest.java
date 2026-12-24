// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PhysicalPickupTest {
    private static ScorePageInterpretation passage(int evidence) {
        var bars = List.of(new MeasureRegion(.1f, .17f, .1f, .9f),
                new MeasureRegion(.2f, .48f, .1f, .9f), new MeasureRegion(.52f, .8f, .1f, .9f));
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 4; i++) {
            notes.add(new ScoreNoteEvent(0, .45f, 5, i, 4, .15f + i * .2f, false, 0, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withBoundaryTies(i == 0 ? evidence : 0));
        }
        return new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 3, 4)), List.of());
    }

    @Test public void incomingShoulderDoesNotPadKnownDocumentStart() {
        var score = passage(2);
        assertEquals(1, ScoreOpeningDuration.provedQuarterBeats(score, 3, 0), 0);
        assertEquals(2, score.notes().get(0).boundaryTies());
        assertTrue(Double.isNaN(ScoreOpeningDuration.provedQuarterBeats(score, 3)));
        assertTrue(Double.isNaN(ScoreOpeningDuration.provedQuarterBeats(score, 3, 1)));
    }

    @Test public void outgoingTiesStillBlockShortening() {
        assertTrue(Double.isNaN(ScoreOpeningDuration.provedQuarterBeats(passage(4), 3, 0)));
        assertTrue(Double.isNaN(ScoreOpeningDuration.provedQuarterBeats(passage(9), 3, 0)));
    }
}
