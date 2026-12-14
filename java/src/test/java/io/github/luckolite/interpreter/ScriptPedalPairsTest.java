// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ScriptPedalPairsTest {
    private static final int W = 480, H = 360;
    private final byte[] ink = new byte[W * H];
    private final PlayingTechniqueDetector.Staff staff = new PlayingTechniqueDetector.Staff(80, 160, 20, 1, 2);
    private final PrintedPedalGlyphs.Mark word = new PrintedPedalGlyphs.Mark(1, 90, 229, 156, 273, .36f);
    private final PrintedPedalGlyphs.Mark star = new PrintedPedalGlyphs.Mark(2, 302, 232, 339, 269, .44f);

    public ScriptPedalPairsTest() {
        Arrays.fill(ink, (byte) 255);
        for (int i = 0; i < 8; i++) {
            double angle = Math.PI * (i / 4.0 + 1.0 / 24);
            int x = 320 + (int) Math.round(Math.cos(angle) * 14);
            int y = 250 + (int) Math.round(Math.sin(angle) * 14);
            for (int j = y - 1; j <= y + 1; j++) Arrays.fill(ink, j * W + x - 1, j * W + x + 2, (byte) 0);
        }
    }

    private ScoreNoteEvent note(int x, int step) {
        return new ScoreNoteEvent(0, x / (float) W, step, 1, 2, (160f - step * 10) / H,
                false, 0, 0, 2, 1, 1, 0, 0, 18, false, 0, false, 0, 0, 1).withStemDirection(1);
    }

    private PrintedPedalColumns.Located locate(boolean up, ScoreNoteEvent... notes) {
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(notes));
        var mark = up ? new PrintedPedalGlyphs.OwnedMark(star, staff, word)
                : new PrintedPedalGlyphs.OwnedMark(word, staff, star);
        return PrintedPedalColumns.locate(mark, score, ink, W, H);
    }

    @Test public void pairedCapitalIgnoresNextAttackUnderTrailingLetters() {
        var notes = new ScoreNoteEvent[]{note(110, 0), note(113, 2), note(148, 3), note(321, 5)};
        assertEquals(110f / W, locate(false, notes).hook().orElseThrow().position(), .0001f);
        assertEquals(321f / W, locate(true, notes).hook().orElseThrow().position(), .0001f);
    }

    @Test public void missingPetalsOrCompetingAttacksLeaveBothUnresolved() {
        assertTrue(locate(false, note(102, 0), note(119, 1), note(320, 2)).hook().isEmpty());
        assertTrue(locate(true, note(102, 0), note(119, 1), note(320, 2)).hook().isEmpty());
        Arrays.fill(ink, (byte) 255);
        assertTrue(locate(false, note(110, 0), note(320, 2)).hook().isEmpty());
    }

    @Test public void starShiftedByLowChordRequiresBothHeadsAndCloseClearance() {
        var first = note(110, 0);
        var low = note(297, -7);
        var high = note(298, -1);
        assertEquals(297f / W, locate(true, first, low, high).hook().orElseThrow().position(), .0001f);
        assertTrue(locate(true, first, low).hook().isEmpty());
        assertTrue(locate(true, first, note(297, -4), high).hook().isEmpty());
        assertTrue(locate(true, first, low, high, note(370, 2)).hook().isEmpty());
    }

    @Test public void paddedReleaseNeedsARealDividerAndClearTail() {
        var bar = new MeasureRegion(0, 361f / W, 0, 1);
        var score = new ScorePageInterpretation(List.of(bar), List.of(note(148, 0), note(250, 1)));
        var pair = new PrintedPedalGlyphs.OwnedMark(star, staff, word);
        assertTrue(PrintedPedalColumns.locate(pair, score, ink, W, H).hook().isEmpty());
        for (int y = 80; y <= 160; y++) ink[y * W + 361] = 0;
        assertEquals(1, PrintedPedalColumns.locate(pair, score, ink, W, H).hook().orElseThrow().measure());
        var blocked = new ScorePageInterpretation(List.of(bar), List.of(note(148, 0), note(463, 1)));
        assertTrue(PrintedPedalColumns.locate(pair, blocked, ink, W, H).hook().isEmpty());
    }

    @Test public void touchingPetalsNeedOneCenterAndTwoIndependentPlanes() {
        byte[] pattern = new byte[37 * 37];
        ink[250 * W + 320] = 0;
        for (int i = 0; i < 37; i++)
            System.arraycopy(ink, (232 + i) * W + 302, pattern, 37 * i, 37);
        var detector = new PrintedPedalGlyphs(new byte[37 * 37], 37, 37, pattern, 37, 37);
        for (int y = 200; y <= 235; y++) ink[y * W + 322] = 0;
        var copy = ink.clone();
        assertNotNull(detector.touchingRelease(ink, copy, W, H, 200, 390, 210, 280, 20));
        assertNull(detector.touchingRelease(ink, ink, W, H, 200, 390, 210, 280, 20));
        Arrays.fill(copy, (byte) 255);
        assertNull(detector.touchingRelease(ink, copy, W, H, 200, 390, 210, 280, 20));
        for (int i = 0; i < 37; i++)
            System.arraycopy(pattern, 37 * i, ink, (232 + i) * W + 202, 37);
        assertNull(detector.touchingRelease(ink, ink.clone(), W, H, 200, 390, 210, 280, 20));
    }
}
