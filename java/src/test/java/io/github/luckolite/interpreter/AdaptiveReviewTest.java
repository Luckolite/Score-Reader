// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class AdaptiveReviewTest {
    private static ScorePageInterpretation passage(int parts, float value) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 3; m++)
            for (int staff = 0; staff < parts; staff++)
                for (int i = 0; i < 4; i++)
                    notes.add(new ScoreNoteEvent(m, .1f + i * .2f, i, staff, parts,
                            (staff + .5f) / parts, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                            m == 1 && staff == 0 && i == 0 ? value : 1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,.3f,0,1),
                new MeasureRegion(.3f,.6f,0,1), new MeasureRegion(.6f,1,0,1)), notes);
    }

    @Test public void requiresClockConflictsOrMultipleAlignedPartsInTheOverfullBar() {
        for (int parts : new int[] {1, 3, 8}) {
            var over = passage(parts, 2);
            assertTrue(RecognitionReview.shouldRetry(over, null, new int[]{1}));
            assertEquals(parts >= 3, RecognitionReview.shouldRetry(over, null, new int[]{0,2}));
            assertEquals(parts >= 3, RecognitionReview.shouldRetry(over, null, new int[0]));
            assertFalse(RecognitionReview.shouldRetry(passage(parts, 1), null, new int[]{1}));
            assertFalse(RecognitionReview.shouldRetry(over.withRests(List.of(
                    new ScoreRestEvent(1, .3f, .2f, .01f, 0, parts, 1))), null, new int[]{1}));
        }
    }

    @Test public void localMeterAndIndependentVoicesMatter() {
        var over = passage(4, 2);
        assertFalse(RecognitionReview.shouldRetry(over.withMeterChanges(List.of(
                new ScoreMeterChange(1,5,4))), null, new int[]{1}));
        var notes = new ArrayList<>(over.notes());
        notes.add(17, notes.get(16));
        assertFalse(RecognitionReview.shouldRetry(new ScorePageInterpretation(over.measures(), notes),
                null, new int[]{1}));
    }

    @Test public void cannotTradeExplicitMarksForMeterSupport() {
        var common = passage(2,1);
        var shortBars = new ArrayList<ScoreNoteEvent>();
        for (var n : common.notes()) if (n.positionInMeasure() < .65) shortBars.add(n);
        var primary = new ScorePageInterpretation(common.measures(), shortBars);
        var meter = List.of(new ScoreMeterChange(0,3,4));
        assertTrue(RecognitionReview.preferRetry(primary, primary.withMeterChanges(meter), null));
        shortBars.set(0, shortBars.get(0).withWrittenAccidental(1));
        var changed = new ScorePageInterpretation(common.measures(),shortBars).withMeterChanges(meter);
        assertFalse(RecognitionReview.preferRetry(primary, changed, null));
    }

    @Test public void boundedReviewAcrossLaterPagesAndDefaultScale() {
        var over = passage(3, 2);
        assertTrue(RecognitionReview.requestReview(over, null, 2048, 2, new int[]{1}));
        assertTrue(RecognitionReview.requestReview(over, null, 2048, 2, new int[0]));
        assertFalse(RecognitionReview.requestReview(passage(1, 2), null, 2048, 2, new int[]{2}));
        assertEquals(1792, RecognitionReview.retryWidth(2048));
        assertEquals(2048, RecognitionReview.retryWidth(1792));
        assertFalse(RecognitionReview.preferRetry(over, passage(3, 1).withMeterChanges(
                List.of(new ScoreMeterChange(0, 3, 4))), null, false));
    }

    @Test public void replacesOnlyTheOverfullLineWhenItsTimingAlsoImproves() {
        var first = passage(3, 2);
        var clean = passage(3, 1);
        assertTrue(java.util.Arrays.toString(RecognitionReview.suspectMeasures(first, null)),
                RecognitionReview.preferRetry(first, clean, null, false));
        assertFalse(RecognitionReview.preferRetry(clean, first, null, false));
        var altered = new ArrayList<>(clean.notes());
        altered.set(0, altered.get(0).withWrittenAccidental(1));
        assertFalse(RecognitionReview.preferRetry(first, new ScorePageInterpretation(
                first.measures(), altered), null, false));
    }
}
