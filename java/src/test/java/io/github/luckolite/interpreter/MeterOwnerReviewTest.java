// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class MeterOwnerReviewTest {
    private static final ScoreMeterChange COMMON = new ScoreMeterChange(0, 4, 4);

    @Test
    public void changedMeterCannotReplaceDisplacedOrDuplicatedOwners() {
        var page = score(0, 0, 0, false);
        assertFalse(RecognitionReview.preferRetry(page, score(.02f, 0, 0, true), COMMON));
        assertFalse(RecognitionReview.preferRetry(page, score(0, .02f, 0, true), COMMON));
        assertFalse(RecognitionReview.preferRetry(page, score(0, 0, .02f, true), COMMON));
        assertFalse(RecognitionReview.preferRetry(score(.5f, 0, 0, false),
                score(.5f, 0, 0, true), COMMON));
    }

    @Test
    public void tolerateRasterRoundingAndBarRefinementWhenSourceLocationsAgree() {
        var page = score(0, 0, 0, false);
        assertTrue(RecognitionReview.preferRetry(page, score(.004f, .001f, 0, true), COMMON));
        assertTrue(RecognitionReview.preferRetry(page, score(0, 0, .001f, true), COMMON));
    }

    private static ScorePageInterpretation score(float dx, float dy, float barShift, boolean retry) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var bars = new ArrayList<MeasureRegion>();
        for (int m = 0; m < 3; m++) {
            float start = .05f + .3f * m + barShift;
            bars.add(new MeasureRegion(start, start + .3f, .1f, .9f));
            for (int staff = 0; staff < 2; staff++) {
                float y = staff == 0 ? .3f : .7f;
                notes.add(new ScoreNoteEvent(m, .1f + dx, 0, staff, 2, y + dy,
                        false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1));
                notes.add(new ScoreNoteEvent(m, .6f, 0, staff, 2, y,
                        false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1));
            }
        }
        var page = new ScorePageInterpretation(bars, notes);
        return retry ? page.withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4))) : page;
    }
}
