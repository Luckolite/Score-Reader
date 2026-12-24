// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class BowlAccidentalTest {
    private static final int W = 400, H = 300, X = 200, Y = 110;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H];
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(50, 130, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(180, 260, 20, 1, 2));

    public BowlAccidentalTest() {
        Arrays.fill(gray, (byte) 255);
    }

    private void ink(int x, int dx, int dy, int width, int height) {
        for (int row = Y + dy; row < Y + dy + height; row++) {
            int p = row * W + x + dx;
            Arrays.fill(gray, p, p + width, (byte) 0);
            Arrays.fill(labels, p, p + width, OmrMeasurePostProcessor.CLEF_OR_KEY);
        }
    }

    private void flat(int x) {
        ink(x, -2, -35, 4, 50);
        ink(x, 1, -11, 13, 5);
        ink(x, 9, -7, 6, 11);
        for (int y = 3; y <= 13; y++) ink(x, 11 - y, y, 6, 1);
    }

    private int result(boolean second, int prior) {
        var note = new ScoreNoteEvent(0, .5f, 2, 0, 2, (float) Y/H, false, 0, 1, prior, 0);
        var notes = second ? List.of(note, note.withStaffStep(3)) : List.of(note);
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .95f)), notes);
        return BowlAccidental.apply(page, labels, gray, W, H, STAFFS).notes().get(0).writtenAccidental();
    }

    @Test public void contrarySharpNeedsBothPrintedBowlAndOctave() {
        var low = new ScoreNoteEvent(0, .5f, -3, 0, 2, (float) Y/H, false, 0, 1, 1, 0).withStemDirection(1);
        var high = low.withStaffStep(4).withWrittenAccidental(-1);
        var repeat = low.withPositionInMeasure(.85f);
        var bars = List.of(new MeasureRegion(0,1,.1f,.95f));
        var score = new ScorePageInterpretation(bars, List.of(low, high, repeat));
        assertEquals(1, BowlAccidental.apply(score, labels, gray, W, H, STAFFS).notes().get(0).writtenAccidental());
        flat(X - 36);
        var fixed = BowlAccidental.apply(score, labels, gray, W, H, STAFFS).notes();
        assertEquals(-1, fixed.get(0).writtenAccidental());
        assertEquals(-1, fixed.get(2).writtenAccidental());
        var lone = new ScorePageInterpretation(bars, List.of(low, repeat));
        assertEquals(1, BowlAccidental.apply(lone, labels, gray, W, H, STAFFS).notes().get(0).writtenAccidental());
        ink(310,0,-18,5,30);
        assertEquals(1, BowlAccidental.apply(score, labels, gray, W, H, STAFFS).notes().get(2).writtenAccidental());
    }

    @Test public void singleFlatNeedsSignOwnershipAndNoSecondDescendingSpine() {
        flat(X - 36);
        assertEquals(-1, result(false, 2));
        assertEquals(0, result(false, 0));
        ink(X - 36, 11, -10, 4, 38);
        assertEquals(2, result(false, 2));
        Arrays.fill(labels, (byte) 0);
        assertEquals(2, result(false, 2));
    }

    @Test public void repeatedLevelBowlsFormDoubleFlat() {
        flat(X - 36);
        flat(X - 55);
        assertEquals(-2, result(false, -1));
        assertEquals(-2, result(false, 2));
    }

    @Test public void displacedFlatNeedsBothNaturalAndSecond() {
        flat(X - 57);
        assertEquals(2, result(true, 2));
        ink(X, -36, -40, 4, 47);
        ink(X, -25, -27, 4, 49);
        assertEquals(2, result(false, 2));
        assertEquals(-1, result(true, 2));
    }

    private int repeated(int accidental, boolean second) {
        var first = new ScoreNoteEvent(0, .5f, 2, 0, 2, (float) Y/H, false, 0, 1, 2, 0);
        var next = new ScoreNoteEvent(0, .85f, 2, 0, 2, (float) Y/H, false, 0, 1, accidental, 0);
        var notes = List.of(first, first.withStaffStep(3), next, next.withStaffStep(second ? 3 : 4));
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .95f)), notes);
        return BowlAccidental.apply(page, labels, gray, W, H, STAFFS).notes().get(2).writtenAccidental();
    }

    @Test public void repeatCarriesOnlyAcrossUnmarkedSecond() {
        flat(X - 57);
        ink(X, -36, -40, 4, 47);
        ink(X, -25, -27, 4, 49);
        assertEquals(-1, repeated(2, true));
        assertEquals(0, repeated(0, true));
        assertEquals(2, repeated(2, false));
        ink(310, 0, -24, 4, 32);
        assertEquals(2, repeated(2, true));
    }
}
