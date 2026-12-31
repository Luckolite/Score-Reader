// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class CompetingTupletNumeralOwnershipTest {
    private static final int W = 400, H = 500;
    private static final String[] THREE = {
        "..#######...",
        ".##########.",
        "###......###",
        "####.....###",
        "####.....###",
        "####.....###",
        ".##.....####",
        ".......####.",
        "......####..",
        "....#####...",
        "....#####...",
        "....#####...",
        "......####..",
        ".......####.",
        "##.....####.",
        "###....####.",
        "###....####.",
        "###....####.",
        ".###....###.",
        "..########..",
        "..########..",
        "....####...."
    };

    private static byte[] image(boolean foreign, boolean own) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[] {foreign ? 150 : -1, own ? 200 : -1})
            if (top >= 0)
                for (int y = 0; y < THREE.length; y++)
                    for (int x = 0; x < 12; x++)
                        if (THREE[y].charAt(x) == '#') gray[(top + y) * W + 180 + x] = 0;
        return gray;
    }

    private static List<ScoreNoteEvent> notes() {
        var n = new ArrayList<ScoreNoteEvent>();
        for (float x : new float[] {156, 186, 216})
            n.add(
                    new ScoreNoteEvent(0, x / W, 0, 1, 2, 260f / H, false, 0, 1, 2, 0, 1)
                            .withStemDirection(1));
        n.add(new ScoreNoteEvent(0, 186f / W, 0, 0, 2, 160f / H, false, 0, 0, 2, 2, 1));
        return n;
    }

    private static List<ScoreNoteEvent> apply(boolean foreign, boolean own) {
        return TripletRhythmDetector.apply(
                notes(), List.of(new MeasureRegion(0, 1, .06f, .604f)), image(foreign, own), W, H);
    }

    @Test
    public void earlierForeignNumeralCannotHideAnOwnedNumeral() {
        var n = apply(true, true);
        assertTrue(
                n.subList(0, 3).stream()
                        .allMatch(
                                x ->
                                        x.tupletDivisor() == 3
                                                && x.tupletNormalNotes() == 2
                                                && x.stemDirection() == 1));
        assertEquals(1, n.get(3).tupletDivisor());
    }

    @Test
    public void aForeignNumeralAloneCannotMarkThisVoice() {
        assertTrue(apply(true, false).subList(0, 3).stream().allMatch(x -> x.tupletDivisor() == 1));
    }

    @Test
    public void ordinarySingleOwnedNumeralKeepsItsExistingResult() {
        assertTrue(apply(false, true).subList(0, 3).stream().allMatch(x -> x.tupletDivisor() == 3));
    }

    @Test
    public void sharedMidpointNeedsMoreThanStaffProximity() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int staff = 0; staff < 2; staff++)
            for (int x : new int[] {140, 180, 220, 260})
                notes.add(new ScoreNoteEvent(0, x / (float) W, 4, staff, 2, (154 + staff * 192f) / H,
                        false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                        .withBeamAndStem(2, staff == 0 ? -1 : 1));
        var bar = new MeasureRegion(0, 1, .2f, .8f);
        var center = new TripletRhythmDetector.Glyph(194, 240, 206, 260);
        for (int row : new int[] {0, 4}) {
            var first = notes.get(row);
            assertFalse(TupletNumeralOwnership.ownsNumeral(center, first, notes, bar, 16, W, H));
            int y = row == 0 ? 236 : 264;
            var local = new TripletRhythmDetector.Glyph(194, y - 10, 206, y + 10);
            assertTrue(TupletNumeralOwnership.ownsNumeral(local, first, notes, bar, 16, W, H));
            assertTrue(TupletNumeralOwnership.ownsNumeral(center, first, notes.subList(row, row + 4),
                    bar, 16, W, H));
        }
    }

    @Test public void detachedNumberAfterShiftedAbbreviationNeedsPrintedPunctuation() {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte)255);
        var digit = new TripletRhythmDetector.Glyph(200,300,211,319);
        for (int i = 0; i < 3; i++) {
            int x = 136 + 14*i;
            int top = i == 1 ? 303 : 309;
            for (int y = top; y < 324; y++) Arrays.fill(ink, y*W+x, y*W+x+10, (byte)0);
        }
        assertFalse(TupletNumeralOwnership.afterAbbreviation(digit,ink,W,H));
        for (int y = 319; y < 324; y++) Arrays.fill(ink, y*W+179, y*W+184, (byte)0);
        assertTrue(TupletNumeralOwnership.afterAbbreviation(digit,ink,W,H));
        for (int y = 309; y < 324; y++) Arrays.fill(ink, y*W+136, y*W+146, (byte)255);
        assertFalse(TupletNumeralOwnership.afterAbbreviation(digit,ink,W,H));
    }
}
