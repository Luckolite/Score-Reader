// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ThreeEighthPickupTest {
    private static ScorePageInterpretation apply(int page, float offset, double rest, int ties) {
        var rows = List.of(new PlayingTechniqueDetector.Staff(40, 104, 16, 0, 3),
                new PlayingTechniqueDetector.Staff(160, 224, 16, 1, 3),
                new PlayingTechniqueDetector.Staff(280, 344, 16, 2, 3));
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 1; i <= 3; i++) for (int s = 0; s < 2; s++)
            notes.add(new ScoreNoteEvent(0, i * .25f + s * .01f, i, s, 3, .2f + s * .3f,
                    false, 0, 1).withBoundaryTies(i == 1 && s == 0 ? ties : 0));
        for (int m = 1; m <= 2; m++) notes.add(new ScoreNoteEvent(m, .25f, 3, 0, 3, .2f, false, 0, 1));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(.05f, .26f, .04f, .95f),
                new MeasureRegion(.28f, .57f, .04f, .95f), new MeasureRegion(.59f, .91f, .04f, .95f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)))
                .withRests(List.of(new ScoreRestEvent(0, .25f, .8f, .05f, 2, 3, .5),
                        new ScoreRestEvent(0, .50f + offset, .8f, .08f, 2, 3, rest)));
        return OpeningPickupContent.pairedChord(score, page, null, null, 600, 400, rows);
    }

    @Test public void threeIndependentLanesProveOneAndAHalfBeats() {
        var score = apply(0, .01f, 1, 2);
        assertTrue(score.openingPickup());
        assertEquals(1.5, ScoreOpeningDuration.provedQuarterBeats(score, 2), 0);
        assertEquals(8, score.notes().size());
        assertEquals(0, score.notes().get(0).boundaryTies());
    }

    @Test public void preserveAmbiguousOrLaterOpenings() {
        assertFalse(apply(1, 0, 1, 0).openingPickup());
        assertFalse(apply(0, .10f, 1, 0).openingPickup());
        assertFalse(apply(0, 0, .5, 0).openingPickup());
        assertFalse(apply(0, 0, 1, 4).openingPickup());
    }
}
