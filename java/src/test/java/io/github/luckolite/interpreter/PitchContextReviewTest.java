// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class PitchContextReviewTest {
    private static ScorePageInterpretation page(int step, int shift) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++)
            for (int i = 0; i < 4; i++)
                notes.add(new ScoreNoteEvent(bar, .12f + .2f * i, bar == 0 ? (i == 1 ? step : i) : i + shift,
                        0, 1, .25f - .005f * (i + bar * shift), false, 0, 0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withClef(ScoreNoteEvent.CLEF_TREBLE));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .5f, 0, 1),
                new MeasureRegion(.5f, 1, 0, 1)), notes);
    }

    private static ScorePageInterpretation replace(ScorePageInterpretation p, int i, ScoreNoteEvent n) {
        var notes = new ArrayList<>(p.notes());
        notes.set(i, n);
        return new ScorePageInterpretation(p.measures(), notes);
    }


    @Test public void headReviewIgnoresOrderButKeepsChordAndStaffDisagreements() {
        var first = page(1, 7);
        var notes = new ArrayList<>(first.notes());
        java.util.Collections.reverse(notes);
        assertEquals(List.of(), PitchContextReview.disputedHeads(first, new ScorePageInterpretation(first.measures(), notes)));
        assertEquals(List.of(0), PitchContextReview.disputedHeads(first, page(2, 7)));
        assertEquals(List.of(), PitchContextReview.disputedHeads(first, first));
        notes.add(new ScoreNoteEvent(1, .12f, 8, 0, 1, .21f, false, 0, 0, 2, 1));
        assertEquals(List.of(1), PitchContextReview.disputedHeads(first, new ScorePageInterpretation(first.measures(), notes)));
        var left = new ScoreNoteEvent(0, .1f, 2, 0, 2, .3f, false, 0, 0, 2, 1);
        var right = new ScoreNoteEvent(0, .1f, 2, 1, 2, .7f, false, 0, 0, 2, 1);
        assertEquals(List.of(0), PitchContextReview.disputedHeads(new ScorePageInterpretation(first.measures(), List.of(left, left)),
                new ScorePageInterpretation(first.measures(), List.of(left, right))));
    }

    @Test public void shiftedBarsAndChangedMeterCannotLocalizeAHeadDispute() {
        var first = page(1, 7);
        var retry = page(2, 7);
        var shifted = new ScorePageInterpretation(List.of(new MeasureRegion(0, .3f, 0, 1),
                new MeasureRegion(.3f, 1, 0, 1)), retry.notes());
        assertEquals(List.of(), PitchContextReview.disputedHeads(first, shifted));
        assertEquals(List.of(), PitchContextReview.disputedHeads(first,
                retry.withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)))));
    }


    private static ScorePageInterpretation bar(List<ScoreNoteEvent> notes, int beats, int unit) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .1f, .9f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, beats, unit)));
    }

    @Test public void courtesySignsDoNotCountAsChangedPitches() {
        for (int step = -3; step < 9; step++) {
            var note = new ScoreNoteEvent(0, .3f, step, 0, 1, .5f, false, 0, 1, 2, 0)
                    .withClef(ScoreNoteEvent.CLEF_TREBLE);
            var first = bar(List.of(note), 3, 4);
            var signed = bar(List.of(note.withWrittenAccidental(-1)), 3, 4);
            assertEquals(List.of(0), PitchContextReview.disputedNotes(first, signed, 0));
            assertEquals(List.of(), PitchContextReview.disputedNotes(first, signed, Integer.MIN_VALUE));
            assertEquals(List.of(), PitchContextReview.disputedNotes(first,
                    bar(List.of(note.withWrittenAccidental(0)), 3, 4), 0));
            assertEquals(List.of(), PitchContextReview.disputedNotes(first,
                    signed.withKeyChanges(List.of(new ScoreKeyChange(0, 2))), 0));
        }
    }

    @Test public void repeatedSharpCanBeCarriedFromTheFirstAttack() {
        var start = new ScoreNoteEvent(0, .2f, 2, 0, 1, .5f, false, 0, 1, 1, 0);
        var last = new ScoreNoteEvent(0, .6f, 2, 0, 1, .5f, false, 0, 1, 2, 0);
        var plain = bar(List.of(start, last), 4, 4);
        var sharp = bar(List.of(start, last.withWrittenAccidental(1)), 4, 4);
        assertEquals(List.of(), PitchContextReview.disputedNotes(plain, sharp, 0));
        assertEquals(List.of(0), PitchContextReview.disputedNotes(sharp,
                bar(List.of(start, last.withWrittenAccidental(0)), 4, 4), 0));
    }

    @Test public void aDifferentDotNeedsTheSameWrittenOwner() {
        var n = new ScoreNoteEvent(0, .22f, 4, 1, 2, .71f, false, 1, 2, 2, 0).withStemDirection(1);
        var page = bar(List.of(n), 4, 4);
        var other = bar(List.of(n.withoutAugmentationDots()), 4, 4);
        assertEquals(List.of(0), PitchContextReview.disputedNotes(page, other, 0));
        var distant = new ScoreNoteEvent(0, .60f, 4, 1, 2, .71f, false, 0, 2, 2, 0);
        assertEquals(List.of(), PitchContextReview.disputedNotes(page, bar(List.of(distant), 4, 4), 0));
        assertEquals(List.of(), PitchContextReview.disputedNotes(page, bar(List.of(n), 4, 4), 0));
    }

    @Test public void impossibleLeadingOvalCannotDiscreditTheRetainedShortBar() {
        var first = new ScoreNoteEvent(0, .25f, 3, 0, 2, .32f, false, 0, 1, 2, 0);
        var whole = new ScoreNoteEvent(0, .05f, 2, 0, 2, .34f, false, 0, 0, 2, 4);
        var primary = List.of(first);
        var extra = List.of(whole, first);
        assertEquals(List.of(), PitchContextReview.disputedNotes(bar(primary, 6, 8), bar(extra, 6, 8), 0));
        assertEquals(List.of(0), PitchContextReview.disputedNotes(bar(extra, 6, 8), bar(primary, 6, 8), 0));
        assertEquals(List.of(0), PitchContextReview.disputedNotes(bar(primary, 4, 4), bar(extra, 4, 4), 0));
    }

    private static int rank(ScorePageInterpretation p, ScorePageInterpretation q) {
        var flags = PitchContextReview.rank(p, q);
        assertEquals(1, flags.size());
        var f = flags.get(0);
        assertEquals(1, f.sourceNoteIndex());
        assertEquals(1, f.retryNoteIndex());
        return f.preference();
    }

    @Test public void stableTransposedIntervalAndStepwiseVoiceSupportOnlyAnExistingAlternative() {
        var old = page(2, 7);
        var retry = page(1, 7);
        assertEquals(2, rank(old, retry));
        assertEquals(-2, rank(retry, old));
        assertTrue(PitchContextReview.rank(old, old).isEmpty());
        assertEquals(2, old.notes().get(1).staffStep());
        assertEquals(1, retry.notes().get(1).staffStep());
    }

    @Test public void localKeyAndInterveningKeyChangeCanInvalidateATransposition() {
        var old = page(2, 4);
        var retry = page(1, 4);
        for (int fifths : new int[] {0, 1}) {
            var key = List.of(new ScoreKeyChange(0, fifths));
            assertEquals(fifths == 0 ? 2 : 0,
                    rank(old.withKeyChanges(key), retry.withKeyChanges(key)));
        }
        var key = List.of(new ScoreKeyChange(1, -2));
        assertEquals(0, rank(old.withKeyChanges(key), retry.withKeyChanges(key)));
        assertTrue(PitchContextReview.rank(old, retry.withKeyChanges(key)).isEmpty());
    }

    @Test public void markedDissonanceTiesAndCompetingRhythmCannotBeRankedAway() {
        var old = page(2, 7);
        var retry = page(1, 7);
        var x = old.notes().get(1);
        var y = retry.notes().get(1);
        assertTrue(PitchContextReview.rank(replace(old, 1, x.withWrittenAccidental(-1)),
                replace(retry, 1, y.withWrittenAccidental(-1))).isEmpty());
        assertTrue(PitchContextReview.rank(replace(old, 1, x.withBoundaryTies(1)), retry).isEmpty());
        assertTrue(PitchContextReview.rank(old, replace(retry, 1, y.withIncomingTie(2))).isEmpty());
        assertTrue(PitchContextReview.rank(old, replace(retry, 1, y.withBeamAndStem(1, 0))).isEmpty());
        assertTrue(PitchContextReview.rank(old, replace(retry, 1, y.withPositionInMeasure(.7f))).isEmpty());
    }

    @Test public void anAlteredRepeatOrIndependentVoiceDefeatsTheMelodicGuess() {
        var old = page(2, 7);
        var retry = page(1, 7);
        var altered = old.notes().get(6).withStaffStep(13);
        assertEquals(0, rank(replace(old, 6, altered), replace(retry, 6, altered)));
        var overlapping = old.notes().get(2).withPositionInMeasure(.32f);
        assertTrue(PitchContextReview.rank(replace(old, 2, overlapping),
                replace(retry, 2, overlapping)).isEmpty());
        var rests = List.of(new ScoreRestEvent(0, .3f, .2f, .01f, 0, 1, 1));
        assertEquals(0, rank(old.withRests(rests), retry.withRests(rests)));
    }

    private static byte[][] image(int middle) {
        byte[] mask = new byte[1024 * 1000], raw = new byte[mask.length];
        java.util.Arrays.fill(raw, (byte) 255);
        for (int line = -2; line <= 2; line++) {
            int row = (middle + line * 20) * 1024;
            for (int x = 110; x < 220; x++) {
                mask[row + x] = OmrMeasurePostProcessor.STAFF;
                raw[row + x] = 24;
            }
        }
        for (int y = 242; y <= 248; y++)
            for (int x = 159; x < 169; x++) {
                mask[y * 1024 + x] = OmrMeasurePostProcessor.NOTEHEAD;
                raw[y * 1024 + x] = 12;
            }
        return new byte[][] {mask, raw};
    }

    @Test public void repeatedFigureNeedsTwoOpticalFitsAndPreservedOwners() {
        var primary = page(2, 7);
        var retry = page(1, 7);
        var first = image(218);
        var next = image(216);
        var request = RecognitionReview.plan(primary, null, 1024, 3, new int[0], first[0], first[1], 1000);
        assertTrue(request.needed());
        assertFalse(request.rhythm());
        assertTrue(RecognitionReview.preferPitch(primary, retry, request, next[0], next[1], 1024, 1000));
        assertFalse(RecognitionReview.preferPitch(primary, retry, request, first[0], first[1], 1024, 1000));
        assertFalse(RecognitionReview.preferPitch(primary, retry, request, next[0], null, 1024, 1000));
        var borderline = image(220);
        assertFalse(RecognitionReview.plan(primary, null, 1024, 3, new int[0],
                borderline[0], borderline[1], 1000).needed());
        assertFalse(RecognitionReview.preferPitch(primary, replace(retry, 7,
                retry.notes().get(7).withWrittenAccidental(1)), request, next[0], next[1], 1024, 1000));
        assertFalse(RecognitionReview.preferPitch(primary, replace(retry, 7,
                retry.notes().get(7).withBeamAndStem(1, 0)), request, next[0], next[1], 1024, 1000));
        assertFalse(RecognitionReview.preferPitch(primary, replace(retry, 0,
                retry.notes().get(0).withPositionInMeasure(.17f)), request, next[0], next[1], 1024, 1000));
    }

}
