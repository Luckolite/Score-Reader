// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class CurvedPickupLayoutTest {
    @Test
    public void sourceQualifiedPickupFollowsSuccessiveCurvedBars() {
        assertEquals(.5, ScoreOpeningDuration.provedQuarterBeats(score(true, false), 2, 0), 0);
        assertTrue(Double.isNaN(ScoreOpeningDuration.provedQuarterBeats(score(false, false), 2, 0)));
    }

    @Test
    public void aNewSystemCannotSupplyTheMissingNeighbor() {
        assertTrue(Double.isNaN(ScoreOpeningDuration.provedQuarterBeats(score(true, true), 2, 0)));
    }

    private static ScorePageInterpretation score(boolean compact, boolean wraps) {
        var bars = List.of(
                new MeasureRegion(.10f, .15f, .20f, .26f),
                new MeasureRegion(.17f, .35f, .188f, .248f),
                wraps ? new MeasureRegion(.015f, .09f, .176f, .236f)
                        : new MeasureRegion(.37f, .56f, .176f, .236f));
        var notes = new ArrayList<ScoreNoteEvent>();
        for (float position : new float[] {.39f, .81f}) {
            var note = new ScoreNoteEvent(0, position, 3, 0, 1, .24f, false, 0, 2, 0);
            notes.add(compact ? note.withCompactOpening() : note);
        }
        for (int bar = 1; bar <= 2; bar++) {
            for (int attack = 0; attack < 4; attack++) {
                notes.add(new ScoreNoteEvent(bar, .10f + attack * .22f, 3, 0, 1, .24f,
                        false, 0, 1, 0));
            }
        }
        return new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 2, 4)), List.of());
    }
}
