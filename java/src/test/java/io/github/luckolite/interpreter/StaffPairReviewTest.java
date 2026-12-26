// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class StaffPairReviewTest {
    private static final int W = 1200, H = 160;
    private final byte[] raw = new byte[W * H], labels = new byte[W * H];

    private void print(boolean joined, boolean heads) {
        Arrays.fill(raw, (byte) 250);
        Arrays.fill(labels, (byte) 0);
        for (int base : new int[] {28, 100}) {
            for (int y = base; y <= base + 24; y += 6)
                Arrays.fill(raw, y * W + 60, y * W + 1140, (byte) 125);
            if (heads) for (int x = 100; x < 1140; x += 80)
                for (int y = base + 12; y < base + 19; y++) {
                    Arrays.fill(raw, y * W + x, y * W + x + 8, (byte) 40);
                    Arrays.fill(labels, y * W + x, y * W + x + 8, OmrMeasurePostProcessor.NOTEHEAD);
                }
        }
        if (joined) for (int y = 28; y <= 132; y++) {
            raw[y * W + 420] = 80;
            raw[y * W + 780] = 80;
        }
    }

    private byte[] detail() {
        byte[] out = raw.clone();
        for (int i = 0; i < out.length; i++) if (out[i] == 125) out[i] = 40;
        return out;
    }

    private ScorePageInterpretation page(int keep, int changed, int shortBar) {
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 3; i++) {
            bars.add(new MeasureRegion(.05f + i * .3f, .35f + i * .3f,
                    keep == 1 ? .52f : .08f, keep == 0 ? .48f : .92f));
            for (int staff = 0; staff < 2; staff++) {
                if (keep >= 0 && staff != keep) continue;
                for (int j = 0; j < 4; j++) {
                    if (shortBar == i && staff == 1 && j == 3) continue;
                    int step = j == 0 && i == changed ? 5 : 4;
                    float y = ((staff == 0 ? 52 : 124) - step * 3f) / H;
                    notes.add(new ScoreNoteEvent(i, .1f + j * .22f, step, keep < 0 ? staff : 0,
                            keep < 0 ? 2 : 1, y, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1));
                }
            }
        }
        return new ScorePageInterpretation(bars, notes).withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
    }

    @Test public void eitherRetainedStaffNeedsItsPrintedCompanion() {
        print(true, true);
        for (int i = 0; i < 2; i++) {
            var a = page(i, -1, -1);
            var request = RecognitionReview.plan(a, null, W, 0, null, labels, raw, H);
            assertTrue(request.needed());
            assertNotNull(request.pair());
            assertTrue(RecognitionReview.restoresPair(a, page(-1, -1, -1), request.pair(), labels, detail(), W, H));
            assertFalse(RecognitionReview.restoresPair(a, page(-1, 1, -1), request.pair(), labels, detail(), W, H));
            assertFalse(RecognitionReview.restoresPair(a, page(-1, -1, 2), request.pair(), labels, detail(), W, H));
        }
    }

    @Test public void independentSystemsEmptyRulesAndMissingLineDoNotTrigger() {
        var a = page(0, -1, -1);
        print(false, true);
        assertNull(StaffGeometryReview.undersampled(a, labels, raw, W, H));
        print(true, false);
        assertNull(StaffGeometryReview.undersampled(a, labels, raw, W, H));
        print(true, true);
        Arrays.fill(raw, 106 * W, 107 * W, (byte) 250);
        assertNull(StaffGeometryReview.undersampled(a, labels, raw, W, H));
        assertNull(StaffGeometryReview.undersampled(a, labels, raw, W, H + 1));
    }

    @Test public void rejectInterpolatedRulesAndUnconnectedBars() {
        print(true, true);
        var a = page(0, -1, -1);
        var b = page(-1, -1, -1);
        var frame = StaffGeometryReview.undersampled(a, labels, raw, W, H);
        assertNotNull(frame);
        assertFalse(RecognitionReview.restoresPair(a, b, frame, labels, raw, W, H));
        assertFalse(RecognitionReview.restoresPair(a, b, frame, null, detail(), W, H));
        print(false, true);
        assertFalse(RecognitionReview.restoresPair(a, b, frame, labels, detail(), W, H));
    }

    @Test public void aCompletePairCannotBeReplacedByTheSameNumberOfNotes() {
        print(true, true);
        var a = page(-1, -1, -1);
        var frame = StaffGeometryReview.undersampled(a, labels, raw, W, H);
        assertNotNull(frame);
        assertFalse(RecognitionReview.restoresPair(a, a, frame, labels, detail(), W, H));
        assertFalse(RecognitionReview.restoresPair(a, page(0, -1, -1), frame, labels, detail(), W, H));
    }

    private ScorePageInterpretation stacked(int numerator) {
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int staff = 0; staff < 2; staff++) {
            var row = page(staff, -1, -1);
            bars.addAll(row.measures());
            for (var n : row.notes()) {
                if (n.positionInMeasure() > .7f) continue;
                notes.add(new ScoreNoteEvent(n.measureIndex() + 3 * staff, n.positionInMeasure(), n.staffStep(),
                        0, 1, n.pageY(), false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1));
            }
        }
        return new ScorePageInterpretation(bars, notes).withMeterChanges(List.of(
                new ScoreMeterChange(0, 4, 4), new ScoreMeterChange(3, numerator, 4)));
    }

    @Test public void repeatedOpeningNeedsConnectedRulesAndCompatibleMeter() {
        print(true, true);
        var a = stacked(4);
        var b = page(-1, -1, -1);
        var frame = RecognitionReview.plan(a, null, W, 0, null, labels, raw, H).pair();
        assertNotNull(frame);
        assertTrue(RecognitionReview.restoresPair(a, b, frame, labels, detail(), W, H));
        assertFalse(RecognitionReview.restoresPair(stacked(3), b, frame, labels, detail(), W, H));
        print(false, true);
        assertNull(RecognitionReview.plan(a, null, W, 0, null, labels, raw, H).pair());
        assertFalse(RecognitionReview.restoresPair(a, b, frame, labels, detail(), W, H));
    }

    @Test public void independentOutlineDistinguishesTwoHeadsFromOne() {
        var frame = new StaffGeometryReview.Pair(60f / H, 140f / H, 10f / H, 10f / W, 70, W, raw);
        Arrays.fill(raw, (byte) 250);
        for (int y = 35; y <= 45; y++) {
            Arrays.fill(raw, y * W + 594, y * W + 607, (byte) 40);
            Arrays.fill(labels, y * W + 594, y * W + 607, OmrMeasurePostProcessor.NOTEHEAD);
        }
        assertTrue(StaffGeometryReview.outline(frame, labels, raw, W, H, .5f, .25f, 4, 0, 0));
        assertFalse(StaffGeometryReview.outline(frame, labels, raw, W, H, .5f, .25f, 4, 0, 1));
        assertFalse(StaffGeometryReview.outline(frame, labels, raw, W, H, .5f, .25f, 3, 0, 0));
        for (int y = 30; y <= 40; y++) {
            Arrays.fill(raw, y * W + 600, y * W + 612, (byte) 40);
            Arrays.fill(labels, y * W + 600, y * W + 612, OmrMeasurePostProcessor.NOTEHEAD);
        }
        assertFalse(StaffGeometryReview.outline(frame, labels, raw, W, H, .5f, .25f, 4, 0, 0));
        assertTrue(StaffGeometryReview.outline(frame, labels, raw, W, H, .5f, .25f, 4, 0, 1));
    }


    @Test public void retainOnlyAnOpeningThatAgreesWithTheStartingKey() {
        print(true, true);
        var empty = page(-1, -1, -1);
        var primary = page(0, -1, -1).withKeyChanges(List.of(new ScoreKeyChange(0, 0)));
        var request = RecognitionReview.plan(primary, null, W, 0, null, labels, raw, H);
        assertNotNull(request.pair());
        var retained = RecognitionReview.keepOpeningKey(primary, empty, request, 0);
        assertEquals(primary.keyChanges(), retained.keyChanges());
        assertEquals(empty.notes(), retained.notes());
        assertSame(empty, RecognitionReview.keepOpeningKey(primary, empty, request, 2));
        assertSame(empty, RecognitionReview.keepOpeningKey(primary, empty, null, 0));
        var changed = empty.withKeyChanges(List.of(new ScoreKeyChange(1, 2)));
        assertSame(changed, RecognitionReview.keepOpeningKey(primary, changed, request, 0));
        assertSame(empty, RecognitionReview.keepOpeningKey(changed, empty, request, 0));
    }

    @Test public void enlargementNeedsOriginalInkAndBothSidesOfTheRecoveredHead() {
        int w = W * 2, h = H * 2;
        var original = new StaffGeometryReview.Pair(.375f, .875f, 6f / H, 6f / W, 70, W, raw);
        var frame = new StaffGeometryReview.Pair(.375f, .875f, 12f / h, 12f / w, 9, w, new byte[w * h]);
        var paper = frame.source();
        byte[] mask = new byte[paper.length];
        Arrays.fill(raw, (byte) 255);
        Arrays.fill(paper, (byte) 255);
        var n = page(0, -1, -1).notes().get(0);
        for (int y = 91; y <= 101; y++) {
            Arrays.fill(paper, y * w + 1193, y * w + 1208, (byte) 60);
            Arrays.fill(mask, y * w + 1193, y * w + 1208, OmrMeasurePostProcessor.NOTEHEAD);
        }
        assertFalse(StaffGeometryReview.supported(original, frame, paper, mask, w, h, .5f, n));
        for (int y = 37; y <= 43; y++) Arrays.fill(raw, y * W + 596, y * W + 605, (byte) 55);
        assertTrue(StaffGeometryReview.supported(original, frame, paper, mask, w, h, .5f, n));
        Arrays.fill(mask, 96 * w, 102 * w, (byte) 0);
        assertFalse(StaffGeometryReview.supported(original, frame, paper, mask, w, h, .5f, n));
    }


    @Test public void sharedShaftNeedsAVisibleReturnAtItsOwnTip() {
        int w = 300, h = 180;
        byte[] ink = new byte[w * h];
        Arrays.fill(ink, (byte) 255);
        var frame = new StaffGeometryReview.Pair(0, 0, 16f / h, 16f / w, 70, w, ink);
        var n = new ScoreNoteEvent(0, .5f, 4, 0, 2, 140f / h, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
        for (int y = 80; y <= 140; y++) Arrays.fill(ink, y * w + 99, y * w + 102, (byte) 0);
        assertFalse(RecognitionReview.visibleFlag(frame, 100d / w, n));
        for (int d = 0; d <= 34; d++) {
            int x = 100 + Math.round(20 * (float) Math.sin(Math.PI * d / 34));
            Arrays.fill(ink, (80 + d) * w + x, (80 + d) * w + x + 3, (byte) 0);
        }
        assertTrue(RecognitionReview.visibleFlag(frame, 100d / w, n));
        assertTrue(RecognitionReview.visibleFlag(frame, 91d / w, n));
        assertFalse(RecognitionReview.visibleFlag(frame, 140d / w, n));
        for (int y = 116; y <= 135; y++) Arrays.fill(ink, y * w + 99, y * w + 102, (byte) 255);
        assertFalse(RecognitionReview.visibleFlag(frame, 100d / w, n));
    }
}
