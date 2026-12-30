// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class RecognitionReviewTest {
    private static final ScoreMeterChange COMMON = new ScoreMeterChange(0, 4, 4);
    private static final ScoreMeterChange TWO = new ScoreMeterChange(0, 2, 4);
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(.05f, .35f, .1f, .9f),
            new MeasureRegion(.35f, .65f, .1f, .9f),
            new MeasureRegion(.65f, .95f, .1f, .9f));

    private static ScoreNoteEvent note(int bar, int hand, int staves, float x, int step, float duration) {
        return new ScoreNoteEvent(bar, x, step, hand, staves, hand == 0 ? .3f : .7f,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration);
    }

    private static ScorePageInterpretation grand(float duration, int step) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 3; bar++) {
            for (int hand = 0; hand < 2; hand++) {
                notes.add(note(bar, hand, 2, .1f, step, duration));
                notes.add(note(bar, hand, 2, .6f, step + 1, duration));
            }
        }
        return new ScorePageInterpretation(BARS, notes);
    }

    private static ScorePageInterpretation row(float x0, float x1, float x2) {
        return new ScorePageInterpretation(BARS, List.of(
                note(1, 0, 1, x0, 0, 1), note(1, 0, 1, x1, 1, 1), note(1, 0, 1, x2, 2, 1)));
    }

    private static Map<String, Object> event(int i, double local) {
        return Map.of("sourceNoteIndex", i, "measureIndex", 1, "startBeat", 4 + local);
    }

    private static int[] flags(ScorePageInterpretation score, List<Map<String, Object>> events) {
        return RecognitionReview.suspectMeasures(score, events, new double[] {0, 4, 8});
    }


    private static List<ScoreNoteEvent> displacedWhole() {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(1, 0, 2, .072f, 7, 4));
        for (int i = 0; i < 4; i++) {
            float x = .185f + .214f * i;
            notes.add(note(1, 0, 2, x, 3, 1).withStemDirection(-1));
            notes.add(note(1, 0, 2, x + .002f, 5, 1).withStemDirection(-1));
        }
        return notes;
    }

    @Test public void independentWholeOnlyExplainsItsOwnDisplacedDownbeat() {
        var score = new ScorePageInterpretation(BARS, displacedWhole());
        var correct = List.of(event(0, 0), event(1, 0), event(2, 0), event(3, 1), event(4, 1),
                event(5, 2), event(6, 2), event(7, 3), event(8, 3));
        assertArrayEquals(new int[0], flags(score, correct));
        assertArrayEquals(new int[0], RecognitionReview.suspectMeasures(score, COMMON));
        var collapsed = new ArrayList<>(correct);
        collapsed.set(3, event(3, 0));
        collapsed.set(4, event(4, 0));
        assertArrayEquals(new int[]{1}, flags(score, collapsed));
        assertArrayEquals(new int[]{1}, flags(score, List.of(event(2, 1), event(0, 1), event(1, 1))));
        assertArrayEquals(new int[]{1}, RecognitionReview.suspectMeasures(
                score, correct, new double[]{0, 4, 7}));
    }

    @Test public void reviewRemainsForMissingShaftOrOtherStaff() {
        var notes = displacedWhole();
        notes.remove(notes.size() - 1);
        var events = List.of(event(0, 0), event(1, 0), event(2, 0));
        assertArrayEquals(new int[]{1}, flags(new ScorePageInterpretation(BARS, notes), events));
        notes = displacedWhole();
        notes.add(note(1, 1, 2, .24f, 4, 1));
        notes.add(note(1, 1, 2, .46f, 5, 1));
        notes.add(note(1, 1, 2, .68f, 6, 1));
        var more = new ArrayList<>(events);
        more.add(event(9, 1));
        more.add(event(10, 1));
        more.add(event(11, 1));
        assertArrayEquals(new int[]{1}, flags(new ScorePageInterpretation(BARS, notes), more));
    }

    @Test public void oneOffsetBetweenChordsIsNotIndependentTimingEvidence() {
        var chords = new ScorePageInterpretation(BARS, List.of(
                note(1, 0, 2, .46f, 2, 1), note(1, 0, 2, .46f, 3, 1),
                note(1, 1, 2, .33f, 4, 2), note(1, 1, 2, .33f, 5, 2),
                note(1, 0, 2, .81f, 2, 1)));
        assertArrayEquals(new int[0], flags(chords, List.of(
                event(0, 1), event(2, 1), event(3, 1), event(1, 1), event(4, 2))));
        assertArrayEquals(new int[] {1}, flags(chords, List.of(
                event(2, 1), event(0, 1), event(3, 1), event(1, 1), event(4, 1))));
        assertArrayEquals(new int[] {1}, flags(chords, List.of(
                event(0, 0), event(1, 1), event(2, 2), event(3, 3))));
    }

    @Test public void staggeredChordsStillFlagAnOverlappingPreviousAttack() {
        var score = new ScorePageInterpretation(BARS, List.of(
                note(1, 0, 2, .12f, 1, 1),
                note(1, 0, 2, .46f, 2, 1), note(1, 0, 2, .46f, 3, 1),
                note(1, 1, 2, .33f, 4, 2), note(1, 1, 2, .33f, 5, 2)));
        assertArrayEquals(new int[] {1}, flags(score, List.of(
                event(1, 1), event(2, 1), event(3, 1), event(4, 1), event(0, .5))));
    }

    @Test public void crowdedSameStemClockRequiresReviewOnlyWhenItsValuesOverlap() {
        var correct = new ArrayList<ScoreNoteEvent>();
        var overfull = new ArrayList<ScoreNoteEvent>();
        var events = new ArrayList<Map<String, Object>>();
        double beat = 0;
        for (int i = 0; i < 24; i++) {
            int flags = i % 3 == 2 ? 2 : 3;
            var attack = note(1, 0, 1, .04f + i * .038f, i % 7, 0).withBeamAndStem(flags, -1);
            correct.add(attack);
            overfull.add(i % 3 == 0 ? attack.withBeamCount(2) : attack);
            events.add(event(i, beat));
            beat += flags == 3 ? .125 : .25;
        }
        var healthy = new ScorePageInterpretation(BARS, correct);
        var conflicting = new ScorePageInterpretation(BARS, overfull);
        assertArrayEquals(new int[0], flags(healthy, events));
        assertArrayEquals(new int[] {1}, flags(conflicting, events));
        assertTrue(RecognitionReview.needsDeepReview(conflicting, COMMON, new int[] {1}));
        assertTrue(RecognitionReview.needsDeepReview(conflicting, COMMON, null));
        assertFalse(RecognitionReview.needsDeepReview(healthy, COMMON, new int[0]));
    }

    @Test public void flagsRepeatedConflictsOncePerBarInScoreOrder() {
        var row = row(.1f, .4f, .7f);
        assertArrayEquals(new int[] {1}, flags(row, List.of(event(1, 1), event(2, 0), event(0, 2))));
        assertArrayEquals(new int[] {1}, flags(row, List.of(event(1, 0), event(2, 0), event(0, 0))));
        assertArrayEquals(new int[] {1}, flags(row(.1f, .103f, .105f),
                List.of(event(0, 0), event(1, 1), event(2, 2))));
        assertArrayEquals(new int[0], flags(row, List.of(event(0, 0), event(1, 2), event(2, 1))));
        assertArrayEquals(new int[0], flags(row(.1f, .103f, .105f),
                List.of(event(0, 0), event(1, .03), event(2, .06))));
    }

    @Test public void followsWrittenClockAndSkipsGraceAndUnownedEvents() {
        var score = row(.1f, .4f, .7f);
        var placement = new ScoreNoteTiming.WrittenPlacement(0, 1, -1, -1, false, 0);
        var grace = new ScoreNoteTiming.WrittenPlacement(0, .1, 0, 0, false, 10);
        assertArrayEquals(new int[0], flags(score, List.of(
                Map.of("sourceNoteIndex", 0, "measureIndex", 1, "startBeat", 7, "writtenPlacement", placement),
                Map.of("sourceNoteIndex", 2, "measureIndex", 1, "startBeat", 4, "writtenPlacement", grace),
                Map.of("measureIndex", 1, "startBeat", 7),
                Map.of("sourceNoteIndex", 0, "measureIndex", 2, "startBeat", 7),
                event(100, 0), event(1, 1), event(2, 2))));
    }

    @Test public void requiresRepeatedWrittenMeterSupportInBothReads() {
        var primary = grand(1, 0);
        var retry = primary.withMeterChanges(List.of(TWO));
        assertTrue(RecognitionReview.shouldRetry(primary, COMMON));
        assertTrue(RecognitionReview.preferRetry(primary, retry, COMMON));
        assertFalse(RecognitionReview.preferRetry(primary, primary, COMMON));
        assertFalse(RecognitionReview.preferRetry(primary, grand(2, 0).withMeterChanges(List.of(TWO)), COMMON));
        assertFalse(RecognitionReview.preferRetry(grand(2, 0), retry, COMMON));
        assertFalse(RecognitionReview.preferRetry(primary,
                primary.withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4))), COMMON));
    }

    @Test public void sparesCleanCommonTimeAndAcceptsExistingReviewEvidence() {
        var clean = grand(2, 0);
        assertFalse(RecognitionReview.shouldRetry(clean, COMMON));
        assertFalse(RecognitionReview.shouldRetry(clean, COMMON, new int[0]));
        assertTrue(RecognitionReview.shouldRetry(clean, COMMON, new int[] {1}));
        assertTrue(RecognitionReview.shouldRetry(grand(1, 0), COMMON, new int[0]));
        assertFalse(RecognitionReview.shouldRetry(clean.withMeterChanges(List.of(TWO)), COMMON, new int[] {1}));
    }

    private static ScorePageInterpretation staggered(int bar) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 3; m++)
            for (int hand = 0; hand < 2; hand++)
                for (int step = 0; step < 4; step++) {
                    float offset = hand == 1 && m == bar ? .2f : 0;
                    notes.add(note(m, hand, 2, .1f + step * .2f + offset, step, 1));
                }
        return new ScorePageInterpretation(BARS, notes);
    }

    @Test public void unchangedMeterRequiresFewerConflictsAndStableWrittenPitches() {
        var primary = staggered(1);
        var clean = staggered(-1);
        assertArrayEquals(new int[] {1}, RecognitionReview.suspectMeasures(primary, COMMON));
        assertTrue(RecognitionReview.preferRetry(primary, clean, COMMON));
        assertFalse(RecognitionReview.preferRetry(primary, staggered(0), COMMON));
        var altered = new ArrayList<>(clean.notes());
        altered.set(0, altered.get(0).withWrittenAccidental(1));
        assertFalse(RecognitionReview.preferRetry(primary, new ScorePageInterpretation(BARS, altered), COMMON));
    }

    @Test public void protectsExistingMeterChangesPickupsAndOtherLayouts() {
        var primary = grand(1, 0);
        var retry = primary.withMeterChanges(List.of(TWO));
        var later = new ScoreMeterChange(2, 3, 4);
        assertFalse(RecognitionReview.shouldRetry(row(.1f, .4f, .7f), COMMON));
        assertFalse(RecognitionReview.shouldRetry(primary.withOpeningPickup(true), COMMON));
        assertFalse(RecognitionReview.shouldRetry(primary.withMeterChanges(List.of(COMMON)), COMMON));
        assertFalse(RecognitionReview.shouldRetry(primary.withMeterChanges(List.of(later)), COMMON));
        assertFalse(RecognitionReview.preferRetry(primary, retry, new ScoreMeterChange(0, 2, 2)));
        assertFalse(RecognitionReview.preferRetry(primary, primary.withMeterChanges(List.of(later)), COMMON));
        assertFalse(RecognitionReview.preferRetry(primary, retry.withMeterChanges(List.of(TWO, later)), COMMON));
        assertFalse(RecognitionReview.preferRetry(primary, retry.withOpeningPickup(true), COMMON));
        assertFalse(RecognitionReview.preferRetry(primary, grand(1, 5).withMeterChanges(List.of(TWO)), COMMON));
        assertFalse(RecognitionReview.preferRetry(primary, null, COMMON));
    }
}
