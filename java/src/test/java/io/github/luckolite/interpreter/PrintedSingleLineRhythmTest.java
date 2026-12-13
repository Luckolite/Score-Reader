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
}
