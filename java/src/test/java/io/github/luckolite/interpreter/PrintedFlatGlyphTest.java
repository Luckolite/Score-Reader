// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PrintedFlatGlyphTest {
    private final int w = 160, h = 150;
    private final byte[] gray = new byte[w * h];

    public PrintedFlatGlyphTest() {
        Arrays.fill(gray, (byte) 255);
    }

    private void rect(int x, int y, int ww, int hh) {
        for (int yy = y; yy < y + hh; yy++)
            for (int xx = x; xx < x + ww; xx++) gray[yy * w + xx] = 0;
    }

    private void flat() {
        rect(60, 50, 3, 41);
        for (int y = 69; y <= 87; y++)
            for (int x = 61; x <= 74; x++) {
                double r = Math.pow((x - 63) / 11d, 2) + Math.pow((y - 78) / 9d, 2);
                if (r >= .4 && r <= 1) gray[y * w + x] = 0;
            }
    }

    private boolean read(int top) {
        return PrintedFlatGlyph.matches(gray, w, h, 60, top, 74, 90, 16);
    }

    @Test
    public void joinedFlatsRequireBothSignsAndTheFollowingCancellation() {
        flat();
        var ink = new byte[w * h];
        Arrays.fill(ink, (byte) 255);
        var labels = new byte[ink.length];
        for (int y = 50; y <= 90; y++)
            for (int x = 60; x <= 74; x++)
                if (gray[y * w + x] == 0)
                    for (int offset : new int[]{16, 16 * w}) {
                        int pixel = y * w + x + offset;
                        ink[pixel] = 0;
                        labels[pixel] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                    }
        var high = new ScoreNoteEvent(0, 110f / w, 6, 0, 2, 78f / h, false, 0, 1)
                .withClef(ScoreNoteEvent.CLEF_TREBLE).withBeamAndStem(1, -1, 0);
        var low = new ScoreNoteEvent(0, 110f / w, 4, 0, 2, 94f / h, false, 0, 1)
                .withClef(ScoreNoteEvent.CLEF_TREBLE).withBeamAndStem(1, -1, 0);
        var next = new ScoreNoteEvent(0, 148f / w, 6, 0, 2, 78f / h, false, 0, 0)
                .withClef(ScoreNoteEvent.CLEF_TREBLE);
        var bar = new MeasureRegion(0, 1, .1f, .9f);
        var marks = new ArrayList<SourceLocalAccidental.ProvedMark>();
        for (int sign : new int[]{ScoreNoteEvent.ACCIDENTAL_FROM_KEY, ScoreNoteEvent.ACCIDENTAL_NATURAL}) {
            var cancel = next.withWrittenAccidental(sign);
            var score = new ScorePageInterpretation(List.of(bar), List.of(high, low, cancel), 1,
                    List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
            var missing = ink.clone();
            for (int row = 0; row < h; row++)
                Arrays.fill(missing, row * w + 60, row * w + 75, (byte) 255);
            assertSame(score, PrintedAccidentalSpineRecovery.reconcileDyadFlats(
                    score, labels, ink, missing, w, h, marks::add));
            assertTrue(marks.isEmpty());
            var changed = PrintedAccidentalSpineRecovery.reconcileDyadFlats(
                    score, labels, ink, ink.clone(), w, h, marks::add);
            if (sign == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                assertSame(score, changed);
                assertTrue(marks.isEmpty());
            } else {
                assertEquals(2, marks.size());
                assertEquals(-1, changed.notes().get(0).writtenAccidental());
                assertEquals(-1, changed.notes().get(1).writtenAccidental());
                assertSame(cancel, changed.notes().get(2));
            }
        }
    }

    @Test
    public void courtesyOctaveNeedsBothPrintedFlatsAndMatchingKey() {
        flat();
        var ink = new byte[260 * 240];
        Arrays.fill(ink, (byte) 255);
        var labels = new byte[ink.length];
        for (int y = 50; y <= 90; y++)
            for (int x = 60; x <= 74; x++)
                if (gray[y * w + x] == 0)
                    for (int offset : new int[]{0, 56}) {
                        int pixel = (y + offset) * 260 + x;
                        ink[pixel] = 0;
                        labels[pixel] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                    }
        var high = new ScoreNoteEvent(0, .1f, 14, 0, 2, 78f / 240, false, 1, 0)
                .withClef(ScoreNoteEvent.CLEF_TREBLE).withBeamAndStem(0, -1, 1);
        var low = new ScoreNoteEvent(0, .1f, 7, 0, 2, 134f / 240, false, 1, 0)
                .withClef(ScoreNoteEvent.CLEF_TREBLE).withBeamAndStem(0, -1, 1).withWrittenAccidental(-1);
        var bar = new MeasureRegion(66f / 260, 246f / 260, .1f, .9f);
        var marks = new ArrayList<SourceLocalAccidental.ProvedMark>();
        for (int key : new int[]{0, -2}) {
            var score = new ScorePageInterpretation(List.of(bar), List.of(high, low), 1,
                    List.of(new ScoreKeyChange(0, key)), List.of(), List.of(), List.of(), List.of(), List.of());
            var missing = ink.clone();
            Arrays.fill(missing, 0, 100 * 260, (byte) 255);
            assertSame(score, PrintedAccidentalSpineRecovery.reconcileDyadFlats(
                    score, labels, ink, missing, 260, 240, marks::add));
            assertTrue(marks.isEmpty());
            var corrected = PrintedAccidentalSpineRecovery.reconcileDyadFlats(
                    score, labels, ink, ink.clone(), 260, 240, marks::add);
            assertEquals(key == 0 ? 0 : 2, marks.size());
            assertEquals(ScoreTiePitchGuard.midi(high, score.keyChanges()),
                    ScoreTiePitchGuard.midi(corrected.notes().get(0), score.keyChanges()));
        }
    }

    @Test
    public void sourceFlatSurvivesStaffCrossings() {
        flat();
        for (int y : new int[] {54, 70, 86}) rect(20, y, 120, 2);
        assertTrue(read(50));
    }

    @Test
    public void truncatedSemanticBoxCanRecoverItsPrintedSpine() {
        flat();
        assertTrue(read(69));
    }

    @Test
    public void naturalKeepsItsLowerRightStem() {
        rect(60, 50, 3, 32);
        rect(71, 60, 3, 31);
        rect(60, 60, 14, 3);
        rect(60, 79, 14, 3);
        assertFalse(read(50));
    }

    @Test
    public void sharpKeepsBothUpperSpines() {
        rect(60, 50, 3, 41);
        rect(71, 50, 3, 41);
        rect(57, 62, 21, 3);
        rect(57, 77, 21, 3);
        assertFalse(read(50));
    }

    @Test
    public void simpleStemHasNoBowl() {
        rect(60, 50, 3, 41);
        assertFalse(read(50));
    }

    @Test
    public void dotWindowBelongsToTheFollowingFlatOnlyWhileConnectedToItsSpine() {
        flat();
        // The lower bowl crosses the same aperture as a rhythm dot.
        rect(60, 82, 9, 4);
        var core = new WrappedTripletDotInk.Center(67, 84);
        assertTrue(WrappedTripletDotInk.singleFlatOwns(gray, w, h, core, 94, 75, 16));
        assertFalse(WrappedTripletDotInk.singleFlatOwns(gray, w, h, core, 94, 90, 16));

        for (int y = 53; y < 80; y++) Arrays.fill(gray, y * w + 59, y * w + 64, (byte) 255);
        assertFalse(WrappedTripletDotInk.singleFlatOwns(gray, w, h, core, 94, 75, 16));
    }

    @Test
    public void adjacentLocalFlatsAreNotAKeyChange() {
        byte[] labels = new byte[400 * 240];
        for (int y = 80; y <= 120; y += 10) for (int x = 20; x < 380; x++) labels[y * 400 + x] = 4;
        RejectedKeyBoundaryTest.flat(labels, 90, 75);
        RejectedKeyBoundaryTest.flat(labels, 105, 75);
        RejectedKeyBoundaryTest.head(labels, 118, 110);
        var result =
                OmrScoreInterpreter.analyze(
                        labels,
                        RejectedKeyBoundaryTest.raw(labels),
                        400,
                        240,
                        RejectedKeyBoundaryTest.M);
        assertTrue(result.keyChanges().isEmpty());
    }

    @Test
    public void completeFlatOutcomeRereadsCallerAndKeepsItsPixels() {
        flat();
        byte[] before = gray.clone();
        assertTrue(read(50));
        assertTrue(read(50));
        assertArrayEquals(before, gray);
        Arrays.fill(gray, (byte) 255);
        byte[] white = gray.clone();
        assertFalse(read(50));
        assertFalse(read(50));
        assertArrayEquals(white, gray);
    }

    @Test
    public void aRepeatedHeadRetainsItsLiteralChromaticSign() {
        var bar = new MeasureRegion(20f / w, 124f / w, 8f / h, 139.2f / h);
        var original = List.of(repeatedHead(45, 2), repeatedHead(89, 0));
        var score = new ScorePageInterpretation(List.of(bar), original);
        flat();
        byte[] labels = new byte[w * h];
        for (int i = 0; i < labels.length; i++)
            if (gray[i] == 0) labels[i] = OmrMeasurePostProcessor.CLEF_OR_KEY;
        var recorded = new ArrayList<SourceLocalAccidental.ProvedMark>();
        var result = PrintedAccidentalSpineRecovery.reconcileRepeatedMonophonicSigns(
                score, labels, gray, gray.clone(), w, h, recorded::add);
        assertEquals(List.of(original.get(0), original.get(1).withWrittenAccidental(-1)), result.notes());
        assertEquals(1, recorded.size());
        assertSame(score, PrintedAccidentalSpineRecovery.reconcileRepeatedMonophonicSigns(
                score, new byte[w * h], gray, gray.clone(), w, h, mark -> fail("unowned flat")));

        byte[] blank = new byte[w * h];
        Arrays.fill(blank, (byte) 255);
        assertSame(score, PrintedAccidentalSpineRecovery.reconcileRepeatedMonophonicSigns(
                score, labels, gray, blank, w, h, mark -> fail("unproved sign")));

        Arrays.fill(gray, (byte) 255);
        rect(62, 50, 3, 45);
        rect(70, 50, 3, 45);
        rect(59, 67, 16, 2);
        rect(59, 83, 16, 2);
        result = PrintedAccidentalSpineRecovery.reconcileRepeatedMonophonicSigns(
                score, new byte[w * h], gray, gray.clone(), w, h, mark -> {});
        assertEquals(List.of(original.get(0), original.get(1).withWrittenAccidental(1)), result.notes());
    }

    private ScoreNoteEvent repeatedHead(int x, int accidental) {
        return new ScoreNoteEvent(0, (x - 20f) / 104f, 3, 0, 1, 76f / h,
                false, 0, 2, accidental, 0)
                .withStemDirection(-1).withClef(ScoreNoteEvent.CLEF_TREBLE);
    }

    @Test
    public void edgeFlatSkipsUnavailableRuleProbeAndKeepsGuardErrors() {
        flat();
        byte[] edge = new byte[w * h];
        Arrays.fill(edge, (byte) 255);
        for (int y = 0; y < h; y++)
            for (int x = 60; x <= 74; x++) edge[y * w + x - 60] = gray[y * w + x];
        byte[] before = edge.clone();
        assertTrue(PrintedFlatGlyph.matches(edge, w, h, 0, 50, 14, 90, 16));
        assertArrayEquals(before, edge);
        assertFalse(PrintedFlatGlyph.matches(null, w, h, 0, 50, 14, 90, 16));
        byte[] shortRaster = {(byte) 231};
        try {
            PrintedFlatGlyph.matches(shortRaster, w, h, 0, 50, 14, 90, 16);
            fail("the original first source-ink read must reject a short raster");
        } catch (ArrayIndexOutOfBoundsException expected) {
            assertEquals((byte) 231, shortRaster[0]);
        }
        Arrays.fill(edge, (byte) 255);
        before = edge.clone();
        for (float gap :
                new float[] {-0f, 0f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY})
            assertFalse(PrintedFlatGlyph.matches(edge, w, h, 0, 50, 14, 90, gap));
        assertFalse(PrintedFlatGlyph.matches(shortRaster, w, h, 0, 50, -1, 90, 16));
        assertArrayEquals(before, edge);
    }

    @Test
    public void dottedShortRepeatRetainsItsLabelOwnedFlat() {
        flat();
        byte[] labels = flatLabels();
        var score = dottedRepeat(false);
        var marks = new ArrayList<SourceLocalAccidental.ProvedMark>();
        var result = PrintedAccidentalSpineRecovery.reconcileRepeatedMonophonicSigns(
                score, labels, gray, gray.clone(), w, h, marks::add);
        assertEquals(score.notes().get(0), result.notes().get(0));
        assertEquals(score.notes().get(1).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FLAT),
                result.notes().get(1));
        assertEquals(1, marks.size());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FLAT, marks.get(0).accidental());
    }

    @Test
    public void dottedRepeatNeedsBothPlanesLabelsAndNoUnresolvedCarry() {
        flat();
        var score = dottedRepeat(false);
        byte[] blank = new byte[w * h];
        Arrays.fill(blank, (byte) 255);
        assertSame(score, PrintedAccidentalSpineRecovery.reconcileRepeatedMonophonicSigns(
                score, new byte[w * h], gray, gray.clone(), w, h, mark -> fail("unowned flat")));
        assertSame(score, PrintedAccidentalSpineRecovery.reconcileRepeatedMonophonicSigns(
                score, flatLabels(), blank, gray, w, h, mark -> fail("raw flat missing")));
        assertSame(score, PrintedAccidentalSpineRecovery.reconcileRepeatedMonophonicSigns(
                score, flatLabels(), gray, blank, w, h, mark -> fail("normalized flat missing")));
        var repeated = dottedRepeat(true);
        assertSame(repeated, PrintedAccidentalSpineRecovery.reconcileRepeatedMonophonicSigns(
                repeated, flatLabels(), gray, gray.clone(), w, h, mark -> fail("unresolved carry")));
    }

    @Test
    public void dottedRepeatPreservesNaturalSharpAndBareStemControls() {
        var score = dottedRepeat(false);
        rect(60, 50, 3, 32);
        rect(71, 60, 3, 31);
        rect(60, 60, 14, 3);
        rect(60, 79, 14, 3);
        assertSame(score, PrintedAccidentalSpineRecovery.reconcileRepeatedMonophonicSigns(
                score, flatLabels(), gray, gray.clone(), w, h, mark -> fail("natural is not a flat")));
        Arrays.fill(gray, (byte) 255);
        rect(60, 50, 3, 41);
        rect(71, 50, 3, 41);
        rect(57, 62, 21, 3);
        rect(57, 77, 21, 3);
        assertSame(score, PrintedAccidentalSpineRecovery.reconcileRepeatedMonophonicSigns(
                score, flatLabels(), gray, gray.clone(), w, h, mark -> fail("sharp is not a flat")));
        Arrays.fill(gray, (byte) 255);
        rect(60, 50, 3, 41);
        assertSame(score, PrintedAccidentalSpineRecovery.reconcileRepeatedMonophonicSigns(
                score, flatLabels(), gray, gray.clone(), w, h, mark -> fail("stem has no bowl")));
    }

    private byte[] flatLabels() {
        byte[] labels = new byte[w * h];
        for (int i = 0; i < labels.length; i++)
            if (gray[i] == 0) labels[i] = OmrMeasurePostProcessor.CLEF_OR_KEY;
        return labels;
    }

    private ScorePageInterpretation dottedRepeat(boolean later) {
        var bar = new MeasureRegion(20f / w, 124f / w, 8f / h, 139.2f / h);
        var lead = new ScoreNoteEvent(0, 25f / 104, 3, 0, 1, 76f / h,
                false, 1, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                .withStemDirection(-1).withClef(ScoreNoteEvent.CLEF_TREBLE);
        var shortNote = new ScoreNoteEvent(0, 69f / 104, 3, 0, 1, 76f / h,
                false, 0, 3, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                .withStemDirection(-1).withClef(ScoreNoteEvent.CLEF_TREBLE);
        return new ScorePageInterpretation(List.of(bar), later
                ? List.of(lead, shortNote, shortNote.withPositionInMeasure(.98f)) : List.of(lead, shortNote));
    }

    private boolean clippedFlat(byte[] source) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var create = type.getDeclaredConstructors()[0];
        create.setAccessible(true);
        var sign = create.newInstance(200, 60, 74, 60, 90, 65f, 76f);
        var head = create.newInstance(210, 78, 98, 70, 86, 88f, 78f);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("pairedFlatBeforeSharp",
                byte[].class, byte[].class, int.class, int.class, type, type, float.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, gray, source, w, h, sign, head, 16f);
    }

    @Test public void clippedPoleCanStillBeConfirmedBeforeBowl() throws Exception {
        flat();
        assertTrue(clippedFlat(gray.clone()));
        assertFalse(clippedFlat(gray));
        byte[] extra = gray.clone();
        for (int y = 52; y < 87; y++) extra[y*w + 72] = 0;
        assertFalse(clippedFlat(extra));
    }

    @Test public void mergedStaffFragmentsNeedTwoClearBreaks() {
        for (int y = 48; y <= 80; y += 16) rect(32, y, 78, 3);
        rect(62, 60, 11, 10);
        assertTrue(OmrScoreInterpreter.brokenRuleSharp(gray, w, h, 55, 75, 48, 80, 16));
        rect(58, 48, 3, 30);
        rect(70, 55, 3, 26);
        assertFalse(OmrScoreInterpreter.brokenRuleSharp(gray, w, h, 55, 75, 48, 80, 16));
    }
}
