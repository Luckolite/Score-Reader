// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.List;
import org.junit.Test;

public class RestWitnessedBeamDurationTest {
    @Test public void opposedRestConfirmsTheCompleteSecondaryBeam() {
        var page = page(.5, .5f, 3);
        assertEquals(2, ScoreNoteTiming.restWitnessedBeamDurations(page).size());
        try (var session = ScoreNoteTiming.beginTimingSession(page)) {
            for (var note : page.notes())
                assertEquals(.25, ScoreNoteTiming.resolvedWrittenDurationBeats(note, page.notes(), 2), 1e-8);
        }
    }

    @Test public void wrongRestDurationSideOrIncompleteRailCannotSupplyProof() {
        assertTrue(ScoreNoteTiming.restWitnessedBeamDurations(page(.25, .5f, 3)).isEmpty());
        assertTrue(ScoreNoteTiming.restWitnessedBeamDurations(page(.5, .2f, 3)).isEmpty());
        assertTrue(ScoreNoteTiming.restWitnessedBeamDurations(page(.5, .5f, 1)).isEmpty());
        assertTrue(ScoreNoteTiming.restWitnessedBeamDurations(page(.5, .5f, 3).withRests(List.of())).isEmpty());
    }

    private static ScorePageInterpretation page(double duration, float restY, int mask) {
        var notes = List.of(note(.35f), note(.49f));
        var group = new ScoreBeamSource.Group("source", List.of(
                new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0,0))),
                new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0,1)))), List.of(mask), List.of());
        return new ScorePageInterpretation(List.of(new MeasureRegion(.05f,.95f,.1f,.8f)),notes)
                .withRests(List.of(new ScoreRestEvent(0,.35f,restY,.05f,0,2,duration)))
                .withBeamSource(ScoreBeamSource.capture(0,2,List.of(group),List.of()));
    }

    private static ScoreNoteEvent note(float x) {
        return new ScoreNoteEvent(0,x,4,0,2,.3f,false,0,2,0,0).withStemDirection(1);
    }
}
