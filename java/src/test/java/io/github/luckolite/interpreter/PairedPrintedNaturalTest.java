// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class PairedPrintedNaturalTest {
    private static final int WIDTH = 180, HEIGHT = 360;

    private static ScoreNoteEvent note(int sign, boolean tied) {
        return new ScoreNoteEvent(0, .6f, 4, 0, 2, .25f, tied, 0, 0, sign, 1);
    }

    private static ScorePageInterpretation score(ScoreNoteEvent... notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(notes),
                0, List.of(), List.of(), List.of(), List.of());
    }

    private static byte[] sign(int offset, boolean sharp, boolean closed) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int y = 50; y <= 130; y += 20) Arrays.fill(ink, y * WIDTH, (y + 1) * WIDTH, (byte) 0);
        for (int y = 62; y <= 118; y++) {
            if (sharp || y <= 103) Arrays.fill(ink, y * WIDTH + 76 + offset, y * WIDTH + 79 + offset, (byte) 0);
            if (sharp || y >= 77) Arrays.fill(ink, y * WIDTH + 87 + offset, y * WIDTH + 90 + offset, (byte) 0);
        }
        for (int x = 76; x <= 89; x++) {
            int mid = Math.round(90 - .42f * (x - 82.5f));
            for (int y = mid - 11; y <= mid + 11; y++)
                if (closed || Math.abs(y - mid) >= 6) ink[y * WIDTH + x + offset] = 0;
        }
        return ink;
    }

    private static List<SourceLocalAccidental.ProvedMark> read(ScorePageInterpretation score,
            byte[] raw, byte[] prepared) {
        return PrintedLocalAccidentalInk.find(score, i -> false, raw, prepared, WIDTH, HEIGHT);
    }

    @Test public void retainsPrintedNaturalAcrossStaffRulesWithoutChangingTheNote() {
        var natural = note(ScoreNoteEvent.ACCIDENTAL_NATURAL, false);
        var score = score(natural);
        var ink = sign(0, false, false);
        var result = read(score, ink, ink.clone());
        assertEquals(List.of(new SourceLocalAccidental.ProvedMark(natural, 0, false)), result);
        assertTrue(PrintedLocalAccidentalInk.find(score, i -> true, ink, ink.clone(), WIDTH, HEIGHT).isEmpty());
    }

    @Test public void requiresTheSameOpenNaturalInBothImages() {
        var score = score(note(ScoreNoteEvent.ACCIDENTAL_NATURAL, false));
        var ink = sign(0, false, false);
        var blank = new byte[ink.length];
        Arrays.fill(blank, (byte) 255);
        for (var bad : List.of(blank, sign(-8, false, false), sign(0, true, false), sign(0, false, true))) {
            assertTrue(read(score, ink, bad).isEmpty());
            assertTrue(read(score, bad, ink).isEmpty());
        }
    }

    @Test public void neverInventsPitchOrBorrowsAnAmbiguousUnison() {
        var ink = sign(0, false, false);
        var natural = note(ScoreNoteEvent.ACCIDENTAL_NATURAL, false);
        assertTrue(read(score(natural, natural), ink, ink.clone()).isEmpty());
        assertTrue(read(score(note(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, false)), ink, ink.clone()).isEmpty());
        assertTrue(read(score(note(ScoreNoteEvent.ACCIDENTAL_NATURAL, true)), ink, ink.clone()).isEmpty());
    }
}
