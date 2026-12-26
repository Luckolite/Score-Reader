// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class MusicalContextReviewTest {
    private static ScorePageInterpretation page(float duration, float peer, float repeat) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++)
            for (int staff = 0; staff < 2; staff++)
                for (int i = 0; i < 4; i++) {
                    int step = (i == 2 ? 9 : i) + bar * 2 + staff;
                    float value = i != 0 ? 1 : staff == 1 ? peer : bar == 0 ? duration : repeat;
                    notes.add(new ScoreNoteEvent(bar, .1f + .2f * i, step, staff, 2,
                            .2f + staff * .45f, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, value));
                }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .5f, 0, 1),
                new MeasureRegion(.5f, 1, 0, 1)), notes);
    }

    private static ScorePageInterpretation replace(ScorePageInterpretation page, int i, ScoreNoteEvent note) {
        var notes = new ArrayList<>(page.notes());
        notes.set(i, note);
        return new ScorePageInterpretation(page.measures(), notes);
    }

    @Test public void repeatedIntervalPatternAddsSupportAcrossAnUnusualLeap() {
        var old = page(2, 1, 1);
        var retry = page(1, 1, 1);
        var evidence = MusicalContextReview.compare(old, retry);
        assertEquals(2, evidence.support());
        assertTrue(evidence.favoursRetry());
        assertFalse(MusicalContextReview.compare(retry, old).safe());
        assertFalse(MusicalContextReview.compare(old, old).favoursRetry());
    }

    @Test public void noChromaticCorrectionOrReplacementOfPrintedOwners() {
        var old = page(2, 1, 1);
        var retry = page(1, 1, 1);
        var n = retry.notes().get(0);
        for (var changed : List.of(n.withStaffStep(1), n.withWrittenAccidental(1),
                n.withStemDirection(1), n.withBoundaryTies(1), n.withLeadingRest(.5f),
                n.withTupletRatio(3, 2), n.withOctaveShift(1),
                n.withPositionInMeasure(.25f), n.withVisualSize(ScoreNoteEvent.VisualSize.CUE))) {
            assertFalse(MusicalContextReview.compare(old, replace(retry, 0, changed)).safe());
        }
        var sharp = n.withWrittenAccidental(1);
        var sameSharp = old.notes().get(0).withWrittenAccidental(1);
        assertEquals(1, MusicalContextReview.compare(replace(old, 0, sameSharp),
                replace(retry, 0, sharp)).support());
    }

    @Test public void keyAndMeterChangesBlockPhraseBorrowing() {
        var old = page(2, 1, 2);
        var retry = page(1, 1, 2);
        assertFalse(MusicalContextReview.compare(old, retry).safe());
        var key = List.of(new ScoreKeyChange(1, -2));
        var meter = List.of(new ScoreMeterChange(1, 3, 4));
        assertFalse(MusicalContextReview.compare(old, retry.withKeyChanges(key)).safe());
        assertTrue(MusicalContextReview.compare(old.withKeyChanges(key), retry.withKeyChanges(key)).favoursRetry());
        assertTrue(MusicalContextReview.compare(old.withMeterChanges(meter),
                retry.withMeterChanges(meter)).favoursRetry());
    }

    @Test public void dissonanceIsAllowedButIndependentRhythmsCannotVote() {
        var old = page(2, .5f, 1);
        var retry = page(1, .5f, 1);
        var result = MusicalContextReview.compare(old, retry);
        assertTrue(result.safe());
        assertFalse(result.favoursRetry());
        assertFalse(MusicalContextReview.compare(page(2, 2, 1), page(1, 1, 1)).favoursRetry());
    }

    @Test public void overlappingVoicesAndPickupDoNotAcquireFalseMeterSupport() {
        var old = page(2, 1, 1);
        var retry = page(1, 1, 1);
        var second = old.notes().get(1).withPositionInMeasure(.1f);
        assertFalse(MusicalContextReview.compare(replace(old, 1, second), replace(retry, 1, second)).safe());
        assertFalse(MusicalContextReview.compare(old.withOpeningPickup(true), retry.withOpeningPickup(true)).safe());
        var rests = List.of(new ScoreRestEvent(0, .3f, .2f, .01f, 0, 2, 1));
        assertFalse(MusicalContextReview.compare(old.withRests(rests), retry.withRests(rests)).safe());
    }
}
