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

    private ScorePageInterpretation markedPage(int shortBar, int index, int mark) {
        var value = page(-1, -1, shortBar);
        var notes = new ArrayList<>(value.notes());
        notes.set(index, notes.get(index).withArticulations(mark));
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        return value.withNotes(notes, owners);
    }

    @Test public void restoredChordMustRetainEveryMarkOnItsWrittenAttack() {
        print(true, true);
        var frame = StaffGeometryReview.undersampled(page(-1, -1, 2), labels, raw, W, H, true);
        assertNotNull(frame);
        int tenuto = NoteArticulation.TENUTO;
        var a = markedPage(2, 0, tenuto);
        var b = markedPage(-1, 0, tenuto);
        assertTrue(RecognitionReview.restoresPair(a, b, frame, labels, detail(), W, H));
        for (int target : new int[] {1, 4, 8})
            assertFalse(RecognitionReview.restoresPair(a, markedPage(-1, target, tenuto),
                    frame, labels, detail(), W, H));
        assertFalse(RecognitionReview.restoresPair(a, markedPage(-1, 0, NoteArticulation.ACCENT),
                frame, labels, detail(), W, H));
        assertFalse(RecognitionReview.restoresPair(a, page(-1, -1, -1), frame, labels, detail(), W, H));
        assertFalse(RecognitionReview.restoresPair(page(-1, -1, 2), b, frame, labels, detail(), W, H));
        assertFalse(RecognitionReview.restoresPair(markedPage(2, 0, NoteOrnament.TRILL),
                markedPage(-1, 0, NoteOrnament.TRILL), frame, labels, detail(), W, H));
    }

    @Test public void anOuterRimCannotOverrideActualThirdHeadInk() {
        Arrays.fill(raw, (byte) 255);
        var frame = new StaffGeometryReview.Pair(52f / H, 124f / H, 6f / H, 6f / W, 65, W, raw);
        var outer = new ScoreNoteEvent(0, .5f, 3, 1, 2, 114f / H, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
        var head = new ScoreNoteEvent(0, .5f, 4, 1, 2, 112f / H, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
        assertTrue(RecognitionReview.splitChordRim(outer, head, head, frame, .5f));
        assertFalse(RecognitionReview.splitChordRim(outer.withStemDirection(1), head, head, frame, .5f));
        assertFalse(RecognitionReview.splitChordRim(outer.withArticulations(NoteArticulation.ACCENT),
                head, head, frame, .5f));
        Arrays.fill(raw, 116 * W + 597, 116 * W + 604, (byte) 25);
        assertFalse(RecognitionReview.splitChordRim(outer, head, head, frame, .5f));
    }

    @Test public void aThirdNeedsTwoLobesAndANarrowWaist() {
        Arrays.fill(raw, (byte) 255);
        var frame = new StaffGeometryReview.Pair(72f / H, 144f / H, 12f / H, 12f / W, 65, W, raw);
        var top = new ScoreNoteEvent(0, .5f, 4, 0, 2, 48f / H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(1);
        var lower = new ScoreNoteEvent(0, .5f, 2, 0, 2, 60f / H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(1);
        var chord = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(top, lower));
        for (int center : new int[] {48, 60}) {
            for (int y = center - 5; y <= center + 5; y++) {
                int radius = 7 - Math.abs(center - y) / 2;
                Arrays.fill(raw, W * y + 600 - radius, W * y + 600 + radius, (byte) 50);
                Arrays.fill(labels, W * y + 600 - radius, W * y + 600 + radius, OmrMeasurePostProcessor.NOTEHEAD);
            }
            assertEquals(center == 60, RecognitionReview.printedThird(chord, 0, frame, labels, raw, W, H, .5f));
        }
        Arrays.fill(raw, W * 54 + 593, W * 54 + 607, (byte) 50);
        Arrays.fill(labels, W * 54 + 593, W * 54 + 607, OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(RecognitionReview.printedThird(chord, 0, frame, labels, raw, W, H, .5f));
    }

    @Test public void sharedStemNeverHidesASpaceAtNormalPitchDistance() {
        Arrays.fill(raw, (byte)255);
        var frame = new StaffGeometryReview.Pair(52f/H,124f/H,6f/H,6f/W,65,W,raw);
        var head = new ScoreNoteEvent(0,.5f,4,1,2,112f/H,false,0,1,2,0);
        var stem = head.withStemDirection(-1);
        var rim = new ScoreNoteEvent(0,.5f,3,1,2,113f/H,false,0,1,2,0).withStemDirection(-1);
        assertTrue(RecognitionReview.splitChordRim(stem,rim,head,frame,.5f));
        assertFalse(RecognitionReview.splitChordRim(stem.withStemDirection(1),rim.withStemDirection(1),head,frame,.5f));
        assertFalse(RecognitionReview.splitChordRim(stem,rim,stem,frame,.5f));
        var separate = new ScoreNoteEvent(0,.5f,3,1,2,115f/H,false,0,1,2,0).withStemDirection(-1);
        assertFalse(RecognitionReview.splitChordRim(stem,separate,head,frame,.5f));
        Arrays.fill(raw,116*W+597,116*W+604,(byte)25);
        assertFalse(RecognitionReview.splitChordRim(stem,rim,head,frame,.5f));
    }

    @Test public void smallSharpAndLaterCancellationNeedTheirOwnPrintedStrokes() {
        var frame = new StaffGeometryReview.Pair(52f/H, 124f/H, 10f/H, 10f/W, 65, W, raw);
        var old = new ScoreNoteEvent(0, .5f, 1, 0, 2, 47f/H, false, 0, 1, 2);
        var sharp = old.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP);
        var natural = old.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
        var prior = new ScoreNoteEvent(0, .2f, 1, 0, 2, 47f/H, false, 0, 1, 1);
        var bars = List.of(new MeasureRegion(0, 1, 0, 1));
        var attack = new ScorePageInterpretation(bars, List.of(sharp));
        var cancel = new ScorePageInterpretation(bars, List.of(prior, natural));
        var alone = new ScorePageInterpretation(bars, List.of(natural));
        for (boolean up : new boolean[]{true, false}) {
            Arrays.fill(raw, (byte)250);
            int left = up ? 585 : 581, right = up ? 589 : 587;
            for (int y = 32; y <= 62; y++) {
                int row = y * W;
                if (up || y <= 53) raw[row + left] = 30;
                if (up || y >= 41) raw[row + right] = 30;
                if (Math.abs(Math.abs(y - 47) - 5) <= 1)
                    Arrays.fill(raw, row + left, row + right + 1, (byte)30);
            }
            Arrays.fill(labels, (byte)0);
            assertFalse(RecognitionReview.recoveredSign(old, attack, 0, frame, labels, .5f));
            assertFalse(RecognitionReview.recoveredSign(old, cancel, 1, frame, labels, .5f));
            Arrays.fill(labels, OmrMeasurePostProcessor.CLEF_OR_KEY);
            assertEquals(up, RecognitionReview.recoveredSign(old, attack, 0, frame, labels, .5f));
            assertEquals(!up, RecognitionReview.recoveredSign(old, cancel, 1, frame, labels, .5f));
            assertFalse(RecognitionReview.recoveredSign(old, alone, 0, frame, labels, .5f));
            assertFalse(RecognitionReview.recoveredSign(sharp, cancel, 1, frame, labels, .5f));
            assertFalse(RecognitionReview.recoveredSign(natural, attack, 0, frame, labels, .5f));
        }
    }

    @Test public void faintDotAtTheDisplacedHeadVetoesTheRim() {
        var frame = new StaffGeometryReview.Pair(52f/H, 124f/H, 10f/H, 10f/W, 65, W, raw);
        var rim = new ScoreNoteEvent(0, .5f, 3, 0, 2, 37f/H, false, 1, 0, 2, 1);
        Arrays.fill(raw, (byte)250);
        assertTrue(RecognitionReview.emptyRimSpace(frame, rim, .5f));
        raw[37 * W + 608] = (byte)193;
        assertFalse(RecognitionReview.emptyRimSpace(frame, rim, .5f));
    }
}
