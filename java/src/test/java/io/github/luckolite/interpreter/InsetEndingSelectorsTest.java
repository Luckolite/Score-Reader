// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class InsetEndingSelectorsTest {
    private static final int W = 600, H = 260;
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(.05f, .25f, .35f, .79f),
            new MeasureRegion(.27f, .55f, .35f, .79f),
            new MeasureRegion(.58f, .9f, .35f, .79f));
    private static final List<PlayingTechniqueDetector.Staff> STAFF = List.of(
            new PlayingTechniqueDetector.Staff(118, 182, 16, 0, 3));
    private static final List<PrintedRepeatGlyphs.Mark> CLOSE = List.of(
            new PrintedRepeatGlyphs.Mark(2, true, .56f, 0, 3));

    private static void rect(byte[] pixels, int x, int y, int w, int h) {
        for (int i = y; i < y + h; i++) Arrays.fill(pixels, i * W + x, i * W + x + w, (byte) 8);
    }

    private static byte[] image(int paper) {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) paper);
        for (int x : new int[]{158, 345}) {
            rect(ink, x, 54, 178, 3);
            rect(ink, x, 54, 3, 21);
            rect(ink, x + 175, 54, 3, 21);
            rect(ink, x + 46, 90, 5, 5);
        }
        rect(ink, 190, 68, 7, 26);
        rect(ink, 186, 70, 6, 4);
        rect(ink, 186, 91, 14, 3);
        two(ink, 370, 70);
        return ink;
    }

    @Test public void insetPunctuationBelowBothHooksIsStillOwnedByTheBrackets() {
        var marks = PrintedEndingBrackets.detect(image(255), image(124), W, H, STAFF, BARS, List.of(), CLOSE);
        assertEquals(2, marks.size());
        assertEquals(List.of(1), marks.get(0).passes());
        assertEquals(List.of(2), marks.get(1).passes());
        assertEquals(1, marks.get(0).start());
        assertEquals(2, marks.get(0).end());
        assertEquals(2, marks.get(1).start());
        assertEquals(3, marks.get(1).end());
    }

    @Test public void lowOcrBoxCanAgreeButCannotContradictTheSelector() {
        var two = new PlayingTechniqueDetector.Word("2.", 366f / W, 68f / H, 399f / W, 97f / H);
        var three = new PlayingTechniqueDetector.Word("3.", two.left(), two.top(), two.right(), two.bottom());
        assertEquals(2, PrintedEndingBrackets.detect(image(255), image(124), W, H, STAFF,
                BARS, List.of(two), CLOSE).size());
        assertTrue(PrintedEndingBrackets.detect(image(255), image(124), W, H, STAFF,
                BARS, List.of(three), CLOSE).isEmpty());
    }

    @Test public void requireTheRepeatAndBothPunctuationMarksWithoutConflictingInk() {
        var a = image(255);
        var b = image(124);
        assertTrue(PrintedEndingBrackets.detect(a, b, W, H, STAFF, BARS, List.of(), List.of()).isEmpty());
        rect(b, 363, 72, 3, 20);
        assertTrue(PrintedEndingBrackets.detect(a, b, W, H, STAFF, BARS, List.of(), CLOSE).isEmpty());
        b = image(124);
        for (int i = 90; i < 95; i++) Arrays.fill(b, i * W + 391, i * W + 396, (byte) 124);
        assertTrue(PrintedEndingBrackets.detect(a, b, W, H, STAFF, BARS, List.of(), CLOSE).isEmpty());
    }

    private static void two(byte[] ink, int x, int y) {
        String[] digit = {"  ####  ", " ###### ", "##    ##", "##    ##", "      ##", "     ###",
                "    ### ", "   ###  ", "  ###   ", " ###    ", "########", "########"};
        for (int row = 0; row < digit.length; row++)
            for (int col = 0; col < digit[row].length(); col++)
                if (digit[row].charAt(col) == '#') rect(ink, x + 2 * col, y + 2 * row, 2, 2);
    }

    private static byte[] diagrams() {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int x : new int[]{158, 345}) {
            rect(ink, x, 54, 178, 3);
            rect(ink, x, 54, 3, 38);
            rect(ink, x + 175, 54, 3, 38);
            rect(ink, x + 35, 76, 20, 3);
            rect(ink, x + 35, 76, 3, 25);
        }
        rect(ink, 172, 68, 4, 23);
        rect(ink, 169, 70, 4, 3);
        rect(ink, 169, 89, 9, 3);
        two(ink, 356, 68);
        return ink;
    }

    @Test public void adjacentDiagramsDoNotMaskPairedPlainDigits() {
        var marks = PrintedEndingBrackets.detect(diagrams(), diagrams(), W, H, STAFF, BARS, List.of(), CLOSE);
        assertEquals(2, marks.size());
        assertEquals(List.of(1), marks.get(0).passes());
        assertEquals(List.of(2), marks.get(1).passes());
    }

    @Test public void diagramsAloneCannotProveAnEnding() {
        var missing = diagrams();
        for (int y = 66; y < 94; y++) Arrays.fill(missing, y * W + 353, y * W + 375, (byte) 255);
        assertTrue(PrintedEndingBrackets.detect(diagrams(), missing, W, H, STAFF, BARS, List.of(), CLOSE).isEmpty());
        assertTrue(PrintedEndingBrackets.detect(diagrams(), diagrams(), W, H, STAFF, BARS, List.of(), List.of()).isEmpty());
        var conflict = new PlayingTechniqueDetector.Word("3.", 356f / W, 68f / H, 372f / W, 92f / H);
        assertTrue(PrintedEndingBrackets.detect(diagrams(), diagrams(), W, H, STAFF, BARS,
                List.of(conflict), CLOSE).stream().noneMatch(m -> m.passes().equals(List.of(2))));
    }

    private static byte[] shaded(byte[] raw, int paper) {
        for (int i = 0; i < raw.length; i++) raw[i] = (byte) ((raw[i] & 255) < 128 ? 36 : paper);
        return raw;
    }

    @Test public void darkPaperStillRequiresTheSameDigitsInBothImages() {
        var marks = PrintedEndingBrackets.detect(diagrams(), shaded(diagrams(), 148),
                W, H, STAFF, BARS, List.of(), CLOSE);
        assertEquals(2, marks.size());
        assertEquals(List.of(1), marks.get(0).passes());
        assertEquals(List.of(2), marks.get(1).passes());
        var missing = diagrams();
        for (int y = 66; y < 94; y++) Arrays.fill(missing, y * W + 353, y * W + 375, (byte) 255);
        assertTrue(PrintedEndingBrackets.detect(diagrams(), shaded(missing, 148),
                W, H, STAFF, BARS, List.of(), CLOSE).isEmpty());
        assertTrue(PrintedEndingBrackets.detect(diagrams(), shaded(diagrams(), 42),
                W, H, STAFF, BARS, List.of(), CLOSE).isEmpty());
    }
}
