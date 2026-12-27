// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class DisplacedSecondReviewTest {
    private static final int W = 1800, H = 300, X = 198;
    private final byte[] raw = new byte[W * H];

    private void fill(int x, int y, int width, int height) {
        for (int i = y; i < y + height; i++)
            Arrays.fill(raw, i * W + x, i * W + x + width, (byte) 45);
    }

    private void print(boolean hollow) {
        Arrays.fill(raw, (byte) 250);
        for (int base : new int[]{42, 180})
            for (int i = 0; i < 5; i++) fill(90, base + 12*i, 1620, 1);
        for (int x : new int[]{630, 1170}) fill(x, 42, 1, 187);
        int axis = X + (hollow ? 7 : 0);
        fill(axis - 12, 67, 11, 10);
        fill(axis, 61, 11, 10);
        if (hollow) {
            for (int y = 0; y < 4; y++) {
                Arrays.fill(raw, (70+y)*W+axis-9, (70+y)*W+axis-4, (byte) 250);
                Arrays.fill(raw, (64+y)*W+axis+3, (64+y)*W+axis+8, (byte) 250);
            }
        }
    }

    private ScorePageInterpretation page(boolean hollow, boolean preview) {
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 3; i++) {
            bars.add(new MeasureRegion(.05f+.3f*i, .35f+.3f*i, .05f, .95f));
            for (int hand = 0; hand < 2; hand++) {
                if (i == 0 && hand == 0) {
                    for (int step : new int[]{3, 4})
                        notes.add(new ScoreNoteEvent(0, .2f+(hollow && preview && step==4 ? 14f/540 : 0),
                                step, 0, 2, (90-6f*step)/H, false, !hollow && preview ? 1 : 0,
                                hollow ? 0 : 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, hollow ? 2 : 0));
                    if (!hollow)
                        notes.add(new ScoreNoteEvent(0, .3f, 6, 0, 2, 54f/H, false, 0, 1,
                                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0));
                }
                for (int j = i == 0 && hand == 0 ? (hollow ? 2 : 1) : 0; j < 4; j++)
                    notes.add(new ScoreNoteEvent(i, .2f*j+.2f, 0, hand, 2, (90+138f*hand)/H,
                            false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1));
            }
        }
        return new ScorePageInterpretation(bars, notes).withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
    }

    private boolean accepts(boolean hollow) {
        var frame = StaffGeometryReview.frame(raw, W, H, .05f, .95f);
        assertNotNull(frame);
        return RecognitionReview.restoresPair(page(hollow, true), page(hollow, false),
                frame, new byte[raw.length], raw, W, H);
    }

    private ScorePageInterpretation quarters(boolean preview, int sign) {
        var from = page(false, preview);
        var notes = new ArrayList<>(from.notes());
        // Replace both eighth attacks with a single quarter chord.
        notes.remove(2);
        notes.set(0, notes.get(0).withBeamDotsAndStem(0, preview ? 1 : 0, sign > 0 ? 1 : 0, 1));
        notes.set(1, notes.get(1).withBeamDotsAndStem(0, preview ? 1 : 0, sign < 0 ? -1 : 0, 1));
        return new ScorePageInterpretation(from.measures(), notes).withMeterChanges(from.meterChanges());
    }

    @Test public void quarterSecondsRequireOnePrintedShaftAndTwoClearDotSpaces() {
        for (int sign : new int[]{1, -1}) {
            print(false);
            var a = quarters(true, sign);
            var b = quarters(false, sign);
            var frame = StaffGeometryReview.frame(raw, W, H, .05f, .95f);
            var labels = new byte[raw.length];
            assertFalse(RecognitionReview.restoresPair(a, b, frame, labels, raw, W, H));
            int start = sign > 0 ? 28 : 66;
            fill(X, start, 1, 44);
            assertTrue(RecognitionReview.restoresPair(a, b, frame, labels, raw, W, H));
            fill(X + 31, 32, 1, 60);
            assertTrue(RecognitionReview.restoresPair(a, b, frame, labels, raw, W, H));
            fill(X, sign > 0 ? 66 : 28, 1, 44);
            assertFalse(RecognitionReview.restoresPair(a, b, frame, labels, raw, W, H));
            for (int row : new int[]{60, 72}) {
                print(false);
                fill(X, start, 1, 44);
                fill(X + 19, row - 1, 3, 3);
                assertFalse(RecognitionReview.restoresPair(a, b, frame, labels, raw, W, H));
            }
        }
    }

    @Test public void detachedEighthDotsNearSpaceEdgesPreventErasure() {
        print(false);
        fill(X + 31, 42, 1, 52);
        assertTrue(accepts(false));
        print(false);
        fill(X + 17, 57, 2, 2);
        assertFalse(accepts(false));
        print(false);
        fill(X + 31, 70, 4, 4);
        assertFalse(accepts(false));
    }

    @Test public void aRealDotOrMissingBodyPreventsRemoval() {
        print(false);
        assertTrue(accepts(false));
        fill(X+17, 70, 4, 4);
        assertFalse(accepts(false));
        print(false);
        for (int y = 67; y < 77; y++) Arrays.fill(raw, y*W+X-12, y*W+X-1, (byte) 250);
        assertFalse(accepts(false));
    }

    @Test public void oneShaftCanReuniteHollowSecondsButOpposedStemsCannot() {
        print(true);
        assertFalse(accepts(true));
        fill(X+7, 66, 2, 40);
        assertTrue(accepts(true));
        fill(X+7, 26, 2, 40);
        assertFalse(accepts(true));
    }

    private ScorePageInterpretation level(boolean preview, float x, float db, int staff) {
        var input = page(false, preview);
        var level = new ScoreDynamicChange(0, x, staff, 2, 0, x, db, 0, true);
        return new ScorePageInterpretation(input.measures(), input.notes(), 0, List.of(), List.of(),
                input.meterChanges(), List.of(), List.of(), List.of(level));
    }

    @Test public void resampledLevelMustStayOnTheSameOpeningAttack() {
        print(false);
        var frame = StaffGeometryReview.frame(raw, W, H, .05f, .95f);
        var initial = level(true, .2f, -4, 0);
        var mask = new byte[raw.length];
        assertTrue(RecognitionReview.restoresPair(initial, level(false, .203f, -4, 0), frame, mask, raw, W, H));
        assertFalse(RecognitionReview.restoresPair(initial, level(false, .211f, -4, 0), frame, mask, raw, W, H));
        assertFalse(RecognitionReview.restoresPair(initial, level(false, .3f, -4, 0), frame, mask, raw, W, H));
        assertFalse(RecognitionReview.restoresPair(initial, level(false, .203f, 3, 0), frame, mask, raw, W, H));
        assertFalse(RecognitionReview.restoresPair(initial, level(false, .203f, -4, 1), frame, mask, raw, W, H));
    }

    @Test public void repeatedPitchRequiresOneLocalOwnerOnTheSameStaff() {
        var old = new ScoreNoteEvent(0, .75f, 5, 0, 2, .5f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1);
        var target = old.withStaffStep(6);
        var peer = new ScoreNoteEvent(0, .75f, 6, 1, 2, .85f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1);
        var bars = List.of(new MeasureRegion(.1f, .9f, .1f, .9f));
        var notes = List.of(target.withPositionInMeasure(.2f), peer, target);
        var page = new ScorePageInterpretation(bars, notes);
        assertEquals(2, RecognitionReview.uniqueNeighbor(page, old, 6, .7f, .02f));
        assertEquals(-1, RecognitionReview.uniqueNeighbor(page, old, 6, .4f, .02f));
        var close = new ScorePageInterpretation(bars, List.of(target, target.withPositionInMeasure(.76f)));
        assertEquals(-1, RecognitionReview.uniqueNeighbor(close, old, 6, .7f, .02f));
    }
}
