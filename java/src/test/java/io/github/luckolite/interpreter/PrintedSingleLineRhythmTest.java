// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class PrintedSingleLineRhythmTest {
    private static final int WIDTH = 300;
    private static final int HEIGHT = 200;
    private static final MeasureRegion BAR = new MeasureRegion(.05f, .95f, .1f, .92f);

    @Test
    public void outsideArtworkRequiresACompleteClosingRuleAndClearMargin() {
        var page = new ScorePageInterpretation(List.of(BAR),
                List.of(note(50, 0).withBeamAndStem(0, 0, 4), note(285, 3).withStemDirection(0)),
                0, List.of(), List.of(), List.of(new ScoreMeterChange(0, 4, 4)), List.of());
        var ink = blank();
        assertSame(page, apply(page, ink));
        fill(ink, 245, 247, 62, 142);
        assertEquals(1, apply(page, ink).notes().size());
        fill(ink, 279, 290, 84, 96);
        assertSame(page, apply(page, ink));
    }

    @Test
    public void dottedQuarterNeedsOnePrintedFlagAndNoSecondTail() {
        var page = page(List.of(note(44, 0).withBeamDotsAndStem(0, 1, 1, 1),
                note(134, 2).withStemDirection(1), note(237, 0)));
        var ink = blank();
        fill(ink, 145, 147, 25, 90);
        assertSame(page, apply(page, ink));
        fill(ink, 148, 160, 37, 42);
        fill(ink, 159, 163, 41, 72);
        assertEquals(1, apply(page, ink).notes().get(1).beamCount());
        fill(ink, 148, 160, 51, 64);
        assertSame(page, apply(page, ink));
    }

    @Test
    public void hollowHeadInShortBarRestoresHalf() {
        var page = page(List.of(note(60, 0), note(222, 0)));
        var ink = blank();
        fill(ink, 49, 71, 84, 96);
        for (int y = 87; y <= 93; y++) Arrays.fill(ink, y * WIDTH + 54, y * WIDTH + 67, (byte) 255);
        fill(ink, 48, 50, 90, 154);
        var result = apply(page, ink);
        assertEquals(2, result.notes().get(0).unbeamedDurationBeats(), 0);
        assertSame(page.notes().get(1), result.notes().get(1));
        fill(ink, 49, 71, 84, 96);
        assertSame(page, apply(page, ink));
    }

    @Test
    public void isolatedDotNeedsAClosedRhythmicContext() {
        var page = page(List.of(note(60, 0), note(155, 1), note(224, 0)));
        var ink = blank();
        fill(ink, 58, 65, 86, 94);
        assertSame(page, apply(page, ink));
        fill(ink, 83, 87, 87, 91);
        var result = apply(page, ink);
        assertEquals(1, result.notes().get(0).augmentationDots());
        assertSame(result, apply(result, ink));
        var tuplet = page(List.of(note(60, 0), note(155, 1).withTupletRatio(3, 2), note(224, 0)));
        assertSame(tuplet, apply(tuplet, ink));
    }

    @Test
    public void quarterAtTerminalBeamNeedsAnUnbrokenRail() {
        var page = page(List.of(note(42, 0).withBeamAndStem(0, -1, 2),
                note(177, 0).withStemDirection(1), note(231, 1).withStemDirection(1)));
        var ink = blank();
        fill(ink, 188, 190, 25, 90);
        fill(ink, 242, 244, 25, 90);
        assertSame(page, apply(page, ink));
        fill(ink, 188, 244, 25, 33);
        var result = apply(page, ink);
        assertEquals(1, result.notes().get(1).beamCount());
        assertSame(result, apply(result, ink));
    }

    @Test
    public void aPhantomHeadOnAThickRailNeedsPositiveInkEvidence() {
        var alias = new ScoreNoteEvent(0, (172 - 15f) / 270, 0, 0, 1, 140f / HEIGHT,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1);
        var notes = List.of(note(40, 2), note(82, 2), note(124, 2), note(166, 2),
                alias, note(208, 2), note(250, 0));
        var page = new ScorePageInterpretation(List.of(BAR), notes, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 3, 8)), List.of());
        var ink = blank();
        fill(ink, 28, 238, 140, 141);
        assertSame(page, apply(page, ink));
        fill(ink, 28, 238, 134, 143);
        fill(ink, 28, 238, 150, 159);
        var result = apply(page, ink);
        assertEquals(6, result.notes().size());
        for (var note : result.notes()) {
            assertEquals(5, note.staffStep());
            assertEquals(2, note.beamCount());
        }
        assertSame(result, apply(result, ink));
    }

    @Test
    public void slashNotationKeepsItsWrittenValues() {
        var page = page(List.of(note(60, 0).withKind(ScoreNoteEvent.Kind.UNPITCHED),
                note(155, 1), note(224, 0)));
        var ink = blank();
        fill(ink, 83, 87, 87, 91);
        assertSame(page, apply(page, ink));
    }

    @Test
    public void aMissingOpeningNeedsBothADottedHeadAndADownstem() {
        var page = page(List.of(note(155, 1), note(224, 0)));
        var ink = blank();
        fill(ink, 47, 72, 82, 98);
        fill(ink, 83, 87, 87, 91);
        assertSame(page, apply(page, ink));
        fill(ink, 47, 49, 90, 160);
        var result = apply(page, ink);
        assertEquals(3, result.notes().size());
        var recovered = result.notes().get(0);
        assertEquals(5, recovered.staffStep());
        assertEquals(1, recovered.augmentationDots());
        assertEquals(1, recovered.unbeamedDurationBeats(), 0);
        assertSame(page.notes().get(0), result.notes().get(1));
        assertSame(result, apply(result, ink));
    }

    @Test
    public void aStemlessDuplicateNextToAQuarterMustHaveAnEmptyCore() {
        var duplicate = note(205, 0).withBeamAndStem(0, 0, 4);
        var page = page(List.of(note(45, 0), note(135, 0), duplicate, note(224, 0)));
        var ink = blank();
        fill(ink, 212, 214, 90, 160);
        var corrected = apply(page, ink);
        assertEquals(3, corrected.notes().size());
        assertSame(page.notes().get(3), corrected.notes().get(2));
        fill(ink, 201, 207, 88, 92);
        assertSame(page, apply(page, ink));
    }

    @Test
    public void handwrittenMarksNeedAnIntactEighthNoteLine() {
        var marks = List.of(note(40, 1), note(84, 1),
                note(88, 0).withStaffStep(12).withStemDirection(0), note(128, 1),
                note(168, 0).withStaffStep(-5).withStemDirection(0), note(172, 1), note(216, 1));
        var page = page(marks).withRests(List.of(new ScoreRestEvent(0, .9f, .5f, .1f, 0, 1, .5)));
        var ink = blank();
        assertSame(page, apply(page, ink));
        for (int x = 40; x <= 216; x += 44) fill(ink, x - 6, x + 6, 85, 95);
        var result = apply(page, ink);
        assertEquals(5, result.notes().size());
        assertEquals(page.rests(), result.rests());
        assertSame(result, apply(result, ink));
    }

    @Test
    public void tiedHalfNeedsItsOwnPrintedDotAfterTheBarline() {
        var first = new MeasureRegion(.05f, .48f, .1f, .92f);
        var second = new MeasureRegion(.52f, .95f, .1f, .92f);
        var lead = new ScoreNoteEvent(0, .2f, 5, 0, 1, 90f / HEIGHT, false,
                1, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2);
        var tied = new ScoreNoteEvent(1, .2f, 5, 0, 1, 90f / HEIGHT, true,
                0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2);
        var page = new ScorePageInterpretation(List.of(first, second), List.of(lead, tied),
                0, List.of(), List.of(), List.of(new ScoreMeterChange(0, 3, 4)), List.of());
        var ink = blank();
        assertSame(page, apply(page, ink));
        fill(ink, 204, 208, 88, 92);
        var corrected = apply(page, ink);
        assertEquals(1, corrected.notes().get(1).augmentationDots());
        assertTrue(corrected.notes().get(1).tiedFromPrevious());
        assertSame(corrected, apply(corrected, ink));
    }

    @Test public void tiltedDottedChordNeedsBothShaftsAndThePrintedDot() {
        var notes = List.of(
                chordHead(60, 80, 5, 0, 0, 1), chordHead(64, 130, 0, 0, 1, 1),
                chordHead(170, 80, 5, 1, 0, 1), chordHead(174, 120, 1, 1, 0, 0));
        var page = page(notes).withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
        var ink = blank();
        for (int y = 48; y <= 130; y++) {
            int dx = Math.round((y - 80) * .08f);
            fill(ink, 71 + dx, 73 + dx, y, y);
            if (y <= 120) fill(ink, 181 + dx, 183 + dx, y, y);
        }
        assertSame(page, apply(page, ink));
        fill(ink, 88, 92, 128, 132);
        var result = apply(page, ink);
        assertEquals(1, result.notes().get(0).augmentationDots());
        var unmarked = page.withMeterChanges(List.of());
        assertEquals(result.notes(), apply(unmarked, ink).notes());
        var triple = page(notes);
        assertSame(triple, apply(triple, ink));
        for (int i : new int[] {0, 2}) {
            var upper = result.notes().get(i);
            var lower = result.notes().get(i + 1);
            assertEquals(upper.positionInMeasure(), lower.positionInMeasure(), 0);
            assertEquals(upper.stemDirection(), lower.stemDirection());
        }
        assertSame(result, apply(result, ink));
        var broken = ink.clone();
        for (int y = 88; y <= 109; y++) Arrays.fill(broken, y * WIDTH + 170, y * WIDTH + 190, (byte) 255);
        assertSame(page, PrintedSingleLineRhythm.apply(page, ink, broken, WIDTH, HEIGHT));
        var opposed = page(List.of(notes.get(0), notes.get(1).withStemDirection(-1), notes.get(2), notes.get(3)))
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
        assertSame(opposed, apply(opposed, ink));
    }

    private static ScoreNoteEvent chordHead(int x, int y, int step, int beams, int dots, int stem) {
        return new ScoreNoteEvent(0, (x - 15f) / 270, step, 0, 1, y / (float) HEIGHT,
                false, dots, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0)
                .withStemDirection(stem);
    }

    @Test
    public void flaggedThirdNeedsBothCoresFlagAndSeparateRails() {
        var high = chordHead(55, 72, 7, 2, 0, -1)
                .withArticulations(NoteOrnament.GRACE | NoteOrnament.GRACE_SLASH);
        var a = chordHead(133, 82, 6, 3, 0, -1);
        var b = chordHead(188, 82, 6, 2, 0, -1);
        var end = chordHead(241, 82, 6, 0, 0, -1);
        var page = page(List.of(high, a, b, end)).withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
        var ink = blank();
        fill(ink, 41, 44, 72, 145);
        fill(ink, 43, 66, 65, 79);
        fill(ink, 121, 176, 136, 145);
        fill(ink, 121, 176, 152, 161);
        fill(ink, 60, 64, 107, 125);
        assertSame(page, apply(page, ink));
        var missing = ink.clone();
        fill(ink, 43, 66, 85, 99);
        assertSame(page, PrintedSingleLineRhythm.apply(page, ink, missing, WIDTH, HEIGHT));
        var result = apply(page, ink);
        assertEquals(5, result.notes().size());
        assertEquals(5, result.notes().get(1).staffStep());
        assertEquals(0, result.notes().get(0).articulations());
        assertEquals(1, result.notes().get(0).beamCount());
        assertEquals(2, result.notes().get(2).beamCount());
        assertSame(result, apply(result, ink));
        assertEquals(result.notes(), apply(page.withMeterChanges(List.of()), ink).notes());
        var triple = page.withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
        assertSame(triple, apply(triple, ink));
        var low = chordHead(52, 92, 5, 0, 0, 1);
        var opposed = page(List.of(high, low, a, b, end)).withMeterChanges(page.meterChanges());
        assertSame(opposed, apply(opposed, ink));
        var shared = page(List.of(low.withStemDirection(-1), high, a, b, end))
                .withMeterChanges(page.meterChanges());
        var pair = apply(shared, ink).notes();
        assertEquals(pair.get(0).positionInMeasure(), pair.get(1).positionInMeasure(), 1e-6);
        for (int y = 152; y <= 161; y++) Arrays.fill(ink, y * WIDTH, (y + 1) * WIDTH, (byte) 255);
        assertSame(page, apply(page, ink));
    }

    @Test public void interiorHalfRestNeedsTwoMatchingBoundedRectanglesOnMiddleRule() {
        var score = new ScorePageInterpretation(List.of(BAR),
                List.of(note(35, 2), note(64, 2), note(93, 2), note(122, 2), note(255, 0)),
                0, List.of(), List.of(), List.of(new ScoreMeterChange(0, 4, 4)), List.of());
        var ink = blank();
        fill(ink, 139, 161, 91, 102);
        assertSame(score, apply(score, ink));
        fill(ink, 18, 279, 102, 102);
        assertSame(score, PrintedSingleLineRhythm.apply(score, ink, blank(), WIDTH, HEIGHT));
        var fixed = apply(score, ink);
        assertEquals(1, fixed.rests().size());
        assertEquals(2, fixed.rests().get(0).durationBeats(), 0);
        assertEquals(2, fixed.notes().get(3).followingRestBeats(), 0);
        assertSame(fixed, apply(fixed, ink));
        var second = ink.clone();
        fill(second, 193, 215, 91, 102);
        assertSame(score, apply(score, second));
        fill(ink, 164, 219, 91, 102);
        assertSame(score, apply(score, ink));
    }

    private static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] ink) {
        return PrintedSingleLineRhythm.apply(score, ink, ink.clone(), WIDTH, HEIGHT);
    }

    private static ScorePageInterpretation page(List<ScoreNoteEvent> notes) {
        return new ScorePageInterpretation(List.of(BAR), notes, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 3, 4)), List.of());
    }

    private static ScoreNoteEvent note(int x, int beams) {
        return new ScoreNoteEvent(0, (x - 15f) / 270, 5, 0, 1, 90f / HEIGHT,
                false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0)
                .withStemDirection(-1);
    }

    private static byte[] blank() {
        var result = new byte[WIDTH * HEIGHT];
        Arrays.fill(result, (byte) 255);
        return result;
    }

    private static void fill(byte[] ink, int x, int right, int y, int bottom) {
        for (int row = y; row <= bottom; row++)
            Arrays.fill(ink, row * WIDTH + x, row * WIDTH + right + 1, (byte) 0);
    }

    private static ScorePageInterpretation fourShafts() {
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 8; i++)
            notes.add(note(30 + 34 * i, i < 2 ? 1 : 2).withStemDirection(1));
        return new ScorePageInterpretation(List.of(BAR), notes, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 2, 4)), List.of());
    }

    private static byte[] risingRails(int rails) {
        var ink = blank();
        for (int x = 40; x <= 142; x++) {
            int y = 33 - (x - 40) / 9;
            for (int r = 0; r < rails; r++) fill(ink, x, x, y + r * 15 - 5, y + r * 15 + 5);
        }
        for (int x = 40; x <= 142; x += 34)
            fill(ink, x - 1, x + 1, 33 - (x - 40) / 9, 90);
        return ink;
    }

    @Test public void twoContinuousRailsRequireFourShaftsAndAgreementAcrossImages() {
        var page = fourShafts();
        var pair = risingRails(2);
        var read = apply(page, pair);
        assertEquals(read.notes(), apply(page.withMeterChanges(List.of()), pair).notes());
        var triple = page.withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
        assertSame(triple, apply(triple, pair));
        for (var note : read.notes()) assertEquals(2, note.beamCount());
        assertSame(page, apply(page, risingRails(1)));
        assertSame(page, apply(page, risingRails(3)));
        assertSame(page, PrintedSingleLineRhythm.apply(page, pair, risingRails(1), WIDTH, HEIGHT));
        for (int y = 38; y <= 54; y++) Arrays.fill(pair, y * WIDTH + 48, y * WIDTH + 68, (byte) 255);
        assertSame(page, apply(page, pair));
        pair = risingRails(2);
        for (int y = 22; y <= 90; y++) Arrays.fill(pair, y * WIDTH + 72, y * WIDTH + 77, (byte) 255);
        assertSame(page, apply(page, pair));
    }

    private static void hook(byte[] ink, int x, int cy) {
        fill(ink, x - 8, x - 2, cy - 13, cy - 7);
        fill(ink, x - 4, x + 7, cy - 7, cy - 6);
        for (int i = -11; i <= 19; i++) {
            int u = x + Math.round(5 - .32f * i);
            fill(ink, u - 1, u + 1, cy + i, cy + i);
        }
    }

    @Test public void bothDetachedHooksMustShareOneContinuousBeam() {
        var triple = page(List.of(note(62, 0)));
        var bar = triple.withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
        var ink = blank();
        hook(ink, 145, 62);
        hook(ink, 229, 62);
        assertSame(bar, apply(bar, ink));
        fill(ink, 145, 229, 53, 61);
        assertSame(triple, apply(triple, ink));
        assertSame(bar, PrintedSingleLineRhythm.apply(bar, ink, blank(), WIDTH, HEIGHT));
        var read = apply(bar, ink);
        assertEquals(2, read.rests().size());
        assertEquals(1, read.notes().get(0).followingRestBeats(), 0);
        assertSame(read, apply(read, ink));
    }

    @Test public void loneHookNeedsBeamAndCanBindAnExistingRestOnce() {
        var bar = page(List.of(note(58, 0), note(145, 1)))
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
        var ink = blank();
        hook(ink, 225, 62);
        assertSame(bar, apply(bar, ink));
        fill(ink, 135, 225, 115, 124);
        assertSame(bar, PrintedSingleLineRhythm.apply(bar, ink, blank(), WIDTH, HEIGHT));
        var read = apply(bar, ink);
        assertEquals(1, read.rests().size());
        assertEquals(.5, read.notes().get(1).followingRestBeats(), 0);
        var rebound = apply(bar.withRests(read.rests()), ink);
        assertEquals(read.rests(), rebound.rests());
        assertEquals(read.notes(), rebound.notes());
        assertSame(read, apply(read, ink));
    }

    @Test public void loweredHookCanLeadAnUpstem() {
        var bar = page(List.of(note(145, 1).withStemDirection(1), note(230, 0)))
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
        var ink = blank();
        fill(ink, 60, 155, 78, 86);
        assertSame(bar, apply(bar, ink));
        hook(ink, 60, 142);
        assertEquals(.5, apply(bar, ink).notes().get(0).leadingRestBeats(), 0);
    }

    @Test public void raisedDoubleBulbRequiresBothBeams() {
        var frame = new RawBeamedTwoBulbRestTest.Scene();
        Arrays.fill(frame.g, (byte) 255);
        for (int y = 117; y <= 154; y++) {
            int x = (int) Math.round(213 - (y - 120) * .23);
            frame.box(x, y, x + 2, y);
        }
        frame.oval(205, 120, 5, 4);
        frame.oval(202, 134, 5, 4);
        var region = new MeasureRegion(180f / 440, 430f / 440,
                (171 - 4.1f * 14) / 300, (171 + 4.1f * 14) / 300);
        var row = new java.util.ArrayList<ScoreNoteEvent>();
        for (int x : new int[] {250, 292, 334})
            row.add(new ScoreNoteEvent(0, (x - 180f) / 250, 8, 0, 1, .44f, false, 0, 2)
                    .withStemDirection(-1));
        var bar = new ScorePageInterpretation(List.of(region), row, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 1, 4)), List.of());
        frame.box(208, 165, 330, 171);
        assertSame(bar, PrintedSingleLineRhythm.apply(bar, frame.g, frame.g, frame.w, frame.h));
        frame.box(208, 176, 330, 182);
        var read = PrintedSingleLineRhythm.apply(bar, frame.g, frame.g.clone(), frame.w, frame.h);
        assertEquals(.25, read.notes().get(0).leadingRestBeats(), 0);
        assertEquals(.25, read.rests().get(0).durationBeats(), 0);
    }

    @Test
    public void openingRestBalancesOnlyTheUnclaimedSilence() {
        var notes = List.of(note(83, 2), note(133, 2).withFollowingRest(1.25f));
        var rests = List.of(new ScoreRestEvent(0, .08f, .4f, .2f, 0, 1, .25),
                new ScoreRestEvent(0, .58f, .5f, .2f, 0, 1, .25),
                new ScoreRestEvent(0, .79f, .5f, .2f, 0, 1, 1));
        var score = new ScorePageInterpretation(List.of(BAR), notes, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 2, 4)), rests);
        assertEquals(.25, apply(score, blank()).notes().get(0).leadingRestBeats(), 0);
        var misplaced = score.withRests(List.of(rests.get(0),
                new ScoreRestEvent(0, .35f, .5f, .2f, 0, 1, .25), rests.get(2)));
        assertSame(misplaced, apply(misplaced, blank()));
        var ambiguous = score.withRests(rests.subList(0, 2));
        assertEquals(0, apply(ambiguous, blank()).notes().get(0).leadingRestBeats(), 0);
    }

    @Test
    public void internalRestNeedsBothPostsAndContinuousBeam() {
        var notes = List.of(note(35, 1), note(65, 1), note(103, 2), note(145, 2), note(245, 2));
        var score = new ScorePageInterpretation(List.of(BAR), notes, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 2, 4)), List.of());
        var ink = blank();
        for (int x : new int[]{103, 145, 245}) {
            fill(ink, x-12, x+11, 84, 96);
            fill(ink, x-12, x-10, 90, 168);
        }
        fill(ink, 91, 234, 144, 152);
        fill(ink, 91, 234, 159, 168);
        fill(ink, 186, 195, 59, 66);
        for (int y = 59; y <= 108; y++) {
            int x = 206 - (y - 62) / 3;
            fill(ink, x-1, x+1, y, y);
        }
        assertTrue(apply(score, ink).rests().isEmpty());
        fill(ink, 180, 189, 79, 86);
        var result = apply(score, ink);
        assertEquals(1, result.rests().size());
        assertEquals(.25, result.notes().get(3).followingRestBeats(), 0);
        for (int y = 140; y <= 170; y++)
            Arrays.fill(ink, y * WIDTH + 170, y * WIDTH + 210, (byte)255);
        assertTrue(apply(score, ink).rests().isEmpty());
    }

    @Test
    public void dottedPairNeedsTwoSeparateTailsAndAnOverfullBar() {
        var notes = List.of(note(44, 1).withBeamDotsAndStem(1, 1, -1),
                note(115, 1), note(165, 1), note(228, 1));
        var page = new ScorePageInterpretation(List.of(BAR), notes, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 2, 4)), List.of());
        var ink = blank();
        fill(ink, 105, 107, 90, 153);
        fill(ink, 106, 121, 142, 150);
        assertSame(page, apply(page, ink));
        fill(ink, 106, 121, 126, 134);
        assertEquals(2, apply(page, ink).notes().get(1).beamCount());
        assertSame(notes.get(1), apply(page(notes), ink).notes().get(1));
        fill(ink, 106, 121, 135, 141);
        assertSame(page, apply(page, ink));
    }

    @Test public void displacedRestMayShareABarWithAHalfOrDottedQuarter() {
        var up = note(145, 1).withStemDirection(1);
        var bar = page(List.of(up, note(230, 0).withBeamAndStem(0, 1, 2)));
        var ink = blank();
        hook(ink, 60, 162);
        assertSame(bar, apply(bar, ink));
        fill(ink, 60, 155, 98, 106);
        assertEquals(.5, apply(bar, ink).notes().get(0).leadingRestBeats(), 0);
        var dotted = page(List.of(note(40, 1).withStemDirection(1), up,
                note(242, 0).withBeamDotsAndStem(0, 1, 1, 1)));
        ink = blank();
        hook(ink, 194, 142);
        fill(ink, 155, 194, 77, 85);
        assertEquals(.5, apply(dotted, ink).notes().get(1).followingRestBeats(), 0);
        fill(ink, 164, 188, 76, 86);
        assertSame(dotted, PrintedSingleLineRhythm.apply(dotted, ink, blank(), WIDTH, HEIGHT));
    }
}
