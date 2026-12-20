// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CroppedOpeningMeterTest {
    private static ScorePageInterpretation repeated(double... durations) {
        var measures = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 4; bar++) {
            measures.add(new MeasureRegion(bar / 4f, (bar + 1) / 4f, .1f, .8f));
            for (int staff = 0; staff < 2; staff++) {
                for (int i = 0; i < durations.length; i++) {
                    float x = .15f + .7f * i / Math.max(1, durations.length - 1);
                    notes.add(new ScoreNoteEvent(bar, x, 0, staff, 2, .2f + staff * .4f,
                            false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, (float) durations[i]));
                }
            }
        }
        return new ScorePageInterpretation(measures, notes);
    }

    @Test
    public void repeatedCompleteShortBarsSupportAnOpeningMeter() {
        assertEquals(new ScoreMeterChange(0, 3, 8),
                CroppedOpeningMeterReview.suggest(repeated(1, .5),
                        new float[]{4, 4, 4, 4}, 2048, 520));
    }

    @Test
    public void existingDupleMeterAndPageShapeRemainAuthoritative() {
        var shortBars = repeated(1, .5);
        assertNull(CroppedOpeningMeterReview.suggest(
                shortBars.withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4))),
                new float[]{4, 4, 4, 4}, 2048, 520));
        assertNull(CroppedOpeningMeterReview.suggest(shortBars,
                new float[]{4, 4, 4, 4}, 2048, 2898));
        assertNull(CroppedOpeningMeterReview.suggest(repeated(1, 1, 1, 1),
                new float[]{4, 4, 4, 4}, 2048, 520));
    }

    @Test
    public void laterCompleteClocksCanRecoverAnOmittedOpeningMeter() {
        assertEquals(new ScoreMeterChange(0, 2, 4),
                CroppedOpeningMeterReview.suggest(repeated(1, 1),
                        new float[]{4, 2, 2, 2}, 2048, 520));
    }

    @Test
    public void establishedOpeningClocksDoNotRevertToTheDefaultAtTheEnd() {
        assertEquals(new ScoreMeterChange(0, 3, 4),
                CroppedOpeningMeterReview.suggest(repeated(1, 1, 1),
                        new float[]{3, 3, 3, 4}, 2048, 520));
    }

    @Test
    public void separateCompleteLongBarsSupportSixQuarterMeter() {
        assertEquals(new ScoreMeterChange(0, 6, 4),
                CroppedOpeningMeterReview.suggest(repeated(1, 1, 1, 1, 1, 1),
                        new float[]{4, 4, 4, 4}, 2048, 520));
    }
}
