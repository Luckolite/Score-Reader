// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class WrappedLowerOctaveTest {
    private static final int WIDTH = 480, HEIGHT = 480, EDGE = 440;
    private static final float GAP = 10f;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(60, 100, GAP, 0, 2),
            new PlayingTechniqueDetector.Staff(170, 210, GAP, 1, 2),
            new PlayingTechniqueDetector.Staff(280, 320, GAP, 0, 2),
            new PlayingTechniqueDetector.Staff(405, 445, GAP, 1, 2));
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(58f / WIDTH, EDGE / (float) WIDTH, 50f / HEIGHT, 217f / HEIGHT),
            new MeasureRegion(58f / WIDTH, EDGE / (float) WIDTH, 271f / HEIGHT, 451f / HEIGHT));

    @Test
    public void continuationKeepsTheUpperPianoStaffThroughItsRisingHook() {
        var out = apply("8vb", "(8)", true, false);
        assertEquals(-1, out.get(0).octaveShift());
        assertEquals(-1, out.get(2).octaveShift());
        assertEquals(0, out.get(3).octaveShift());
        assertEquals(0, out.get(1).octaveShift());
        assertEquals(0, out.get(4).octaveShift());
    }

    @Test
    public void continuationNeedsTheExplicitDirectionParenthesesAndAnOpenPriorRail() {
        assertEquals(0, apply("8va", "(8)", true, false).get(2).octaveShift());
        assertEquals(0, apply("8vb", "8", true, false).get(2).octaveShift());
        assertEquals(0, apply("8vb", "(8)", true, true).get(2).octaveShift());
        assertEquals(0, apply("8vb", "(8)", false, false).get(2).octaveShift());
    }

    @Test
    public void preservesAnExactContinuationCaptionAtTheOcrIngress() {
        assertTrue(MusicalOcrEvidence.parenthesizedOctaveContinuation("(8)"));
        assertTrue(MusicalOcrEvidence.parenthesizedOctaveContinuation("  5 (8)  "));
        assertFalse(MusicalOcrEvidence.parenthesizedOctaveContinuation("8"));
        assertFalse(MusicalOcrEvidence.parenthesizedOctaveContinuation("(8) notes"));
        assertEquals(0, OctaveMarkDetector.shift("(8)"));
    }

    private static List<ScoreNoteEvent> apply(
            String opening, String continuation, boolean rising, boolean priorClosed) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int x = 168; x <= 432; x += 11)
            Arrays.fill(ink, 140 * WIDTH + x, 140 * WIDTH + x + 6, (byte) 0);
        if (priorClosed)
            for (int y = 128; y <= 140; y++) ink[y * WIDTH + 437] = 0;
        for (int x = 56; x <= 342; x += 11)
            Arrays.fill(ink, 363 * WIDTH + x, 363 * WIDTH + x + 6, (byte) 0);
        // A barline intersects the rail but cannot look like the terminal hook.
        for (int y = 280; y < 438; y++) ink[y * WIDTH + 195] = 0;
        for (int offset = 0; offset <= 13; offset++)
            ink[(363 + (rising ? -offset : offset)) * WIDTH + 352] = 0;
        return OctaveMarkDetector.apply(
                List.of(word(opening, 149, 126, 171, 145), word(continuation, 41, 346, 57, 370)),
                STAFFS, BARS, new ArrayList<>(List.of(note(0, 190, 90, 0), note(0, 190, 200, 1),
                        note(1, 180, 310, 0), note(1, 391, 310, 0), note(1, 180, 431, 1))),
                ink, WIDTH, HEIGHT);
    }

    private static PlayingTechniqueDetector.Word word(String caption, int l, int t, int r, int b) {
        return new PlayingTechniqueDetector.Word(caption, l / (float) WIDTH, t / (float) HEIGHT,
                r / (float) WIDTH, b / (float) HEIGHT);
    }

    private static ScoreNoteEvent note(int measure, int x, int y, int staff) {
        return new ScoreNoteEvent(measure, (x - 58f) / (EDGE - 58), 1, staff, 2,
                y / (float) HEIGHT, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2);
    }
}
