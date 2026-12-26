// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** Original two-level drawing with a dotted distractor and competing numerals. */
public class NestedTupletOwnershipTest {
    private static final int W = 600, H = 325;
    private final byte[] ink = new byte[W * H];

    private void rect(int x, int y, int width, int height) {
        for (int i = 0; i < height; i++) Arrays.fill(ink, (i+y)*W+x, (i+y)*W+x+width, (byte) 0);
    }

    private void three(int x0, int y0) {
        // Same independent test figure as PairedPrintedTripletsTest.
        int[] rows = {0x1fc00,0x7ff00,0x7ffc0,0xfc7c0,0xfc3e0,0xfc3e0,0x7e1e0,0x7e080,0x3f000,0x1f000,0x7f80,0x3fc0,0xffc0,0x1fc00,0x1f800,0x1f800,0x1f800,0x1f80c,0x1fc0e,0xfc0f,0x7e1f,0x3fff,0x1ffe,0x7fc};
        for (int y = 0; y < rows.length; y++)
            for (int x = 0; x < 20; x++) if ((rows[y] & (1 << x)) != 0) rect(x0+x, y0+y, 1, 1);
    }

    private void six(int x0) {
        for (int y = 0; y < 28; y++) for (int x = 0; x < 18; x++) {
            double outer = Math.pow((x-8)/6., 2) + Math.pow((y-18)/7., 2);
            double inner = Math.pow((x-8)/4., 2) + Math.pow((y-18)/5., 2);
            if (outer <= 1 && inner >= 1 || y >= 1 && y <= 17 && Math.abs(x-(14-y*.72)) <= 1.2)
                rect(x0+x, 96+y, 1, 1);
        }
    }

    private void draw() {
        Arrays.fill(ink, (byte) 255);
        for (int i = 0; i < 6; i++) rect(170+i*40, 132, 3, 81);
        rect(170, 132, 203, 9);
        rect(170, 147, 203, 9);
        rect(110, 76, 112, 3);
        rect(258, 76, 115, 3);
        rect(110, 76, 3, 18);
        rect(370, 76, 3, 18);
        three(230, 65);
    }

    private TripletRhythmDetector.Rhythm read() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 6; i++)
            notes.add(new ScoreNoteEvent(0, (120+i*40)/520f, 4, 0, 1, 213f/H,
                    false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withBeamAndStem(2, 1));
        var rest = new ScoreRestEvent(0, 70f/520, 213f/H, 39f/H, 0, 1, .5);
        var bar = new MeasureRegion(40f/W, 560f/W, 133f/H, 293f/H);
        return TripletRhythmDetector.withRests(notes, List.of(rest), List.of(bar), ink, ink.clone(), W, H);
    }

    @Test public void distinctInnerSixAndTwoHooksSupportNestedRatio() {
        draw();
        six(262);
        rect(325, 108, 4, 4);
        var r = read();
        for (var n : r.notes()) assertEquals(9, n.tupletDivisor());
        assertEquals(1./3, r.rests().get(0).durationBeats(), 1e-6);
    }

    @Test public void competingFiguresDoNotBorrowTheOuterNumeral() {
        draw();
        six(262);
        six(320);
        var r = read();
        for (var n : r.notes()) assertEquals(1, n.tupletDivisor());
        assertEquals(.5, r.rests().get(0).durationBeats(), 1e-6);
    }

    @Test public void enclosingTripletDoesNotBelongToInteriorAttacks() {
        draw();
        for (var n : read().notes()) assertEquals(1, n.tupletDivisor());
        three(246, 98);
        assertTrue(read().notes().stream().anyMatch(n -> n.tupletDivisor() == 3));
    }

    private ScorePageInterpretation page() {
        var r = read();
        var bar = new MeasureRegion(40f/W, 560f/W, 133f/H, 293f/H);
        return new ScorePageInterpretation(List.of(bar), r.notes(), 1, List.of(),
                List.of(), List.of(), r.rests(), List.of(), List.of());
    }

    @Test public void competingNestedNumeralsOnlyFlagTheSelectedRaster() {
        draw();
        six(262);
        six(320);
        var score = page();
        var review = new NestedSextupletPrint.Review();
        var inkBefore = ink.clone();
        review.observe(score, ink, W, H);
        assertEquals(List.of(0), review.selected(score));
        assertTrue(review.selected(page()).isEmpty());
        assertArrayEquals(inkBefore, ink);
        for (var note : score.notes()) assertEquals(1, note.tupletDivisor());
        assertEquals(.5, score.rests().get(0).durationBeats(), 1e-6);
    }

    @Test public void resolvedStackAndSingleFigureStayQuiet() {
        draw();
        var outer = page();
        var review = new NestedSextupletPrint.Review();
        review.observe(outer, ink, W, H);
        assertTrue(review.selected(outer).isEmpty());
        six(262);
        var complete = page();
        review.observe(complete, ink, W, H);
        assertTrue(review.selected(complete).isEmpty());
        six(320);
        var disputed = page();
        review.observe(disputed, ink, W-1, H);
        assertTrue(review.selected(disputed).isEmpty());
    }

    private void openFive() {
        rect(269, 98, 9, 3);
        rect(268, 101, 3, 4);
        rect(267, 105, 3, 2);
        rect(266, 107, 10, 1);
        rect(273, 108, 4, 2);
        rect(263, 110, 4, 5);
        rect(273, 110, 4, 5);
        rect(265, 115, 10, 1);
        rect(266, 116, 8, 1);
        rect(268, 117, 4, 1);
    }

    @Test public void openFiveCannotSupplyTheInnerSixOrBorrowTheOuterThree() {
        draw();
        openFive();
        assertTrue(TupletNumeralShapes.looksLikeFive(ink, W, 263, 98, 15, 20));
        var rhythm = read();
        for (var n : rhythm.notes()) assertEquals(1, n.tupletDivisor());
        assertEquals(.5, rhythm.rests().get(0).durationBeats(), 1e-6);
    }

    @Test public void looseSixOutlineCannotOverruleTheSourceFive() {
        draw();
        openFive();
        assertNull(TupletNumeralSearch.findContrastedNumeral(ink, W, H, 160, 360, 213, 213,
                20, true, Float.NaN, Float.NaN, 6));
    }
}
