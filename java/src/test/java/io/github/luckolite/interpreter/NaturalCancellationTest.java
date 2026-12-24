// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class NaturalCancellationTest {
    private static final int W = 160, H = 100;

    private static void stroke(byte[] g, int x, int y, int w, int h) {
        for (int i = 0; i < h; i++) Arrays.fill(g, (i + y) * W + x, (i + y) * W + x + w, (byte) 0);
    }

    private static byte[] ink() {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte) 255);
        stroke(g, 65, 16, 3, 46);
        stroke(g, 76, 38, 3, 46);
        stroke(g, 65, 38, 14, 6);
        stroke(g, 65, 56, 14, 6);
        return g;
    }

    @Test public void aStaffRuleCanPassBetweenTheCrossbars() {
        var g = ink();
        stroke(g, 0, 49, W, 2);
        assertTrue(NaturalCancellation.confirmed(g, g.clone(), W, H, 100, 50, 20));
        assertTrue(NaturalCancellation.confirmed(g, g.clone(), W, H, 100, 51, 19));
    }

    @Test public void ledgerNaturalAlsoNeedsAnIndependentlyMarkedOctave() {
        var g = ink();
        var bars = List.of(new MeasureRegion(0, 1, .1f, .9f));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(0, 40, 10, 0, 2),
                new PlayingTechniqueDetector.Staff(0, 80, 20, 1, 2));
        var keys = List.of(new ScoreKeyChange(0, -4));
        var n = new ScoreNoteEvent(0, .625f, -3, 1, 2, .5f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withStemDirection(1).withClef(ScoreNoteEvent.CLEF_BASS);
        var octave = n.withStaffStep(4).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
        var single = new ScorePageInterpretation(bars, List.of(n), 0, keys, List.of());
        var pair = new ScorePageInterpretation(bars, List.of(n, octave), 0, keys, List.of());
        assertSame(single, NaturalCancellation.apply(single, g, g.clone(), W, H, staffs));
        var fixed = NaturalCancellation.apply(pair, g, g.clone(), W, H, staffs);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_NATURAL, fixed.notes().get(0).writtenAccidental());
        Arrays.fill(g, (byte) 255);
        assertSame(pair, NaturalCancellation.apply(pair, g, g.clone(), W, H, staffs));
    }

    @Test public void bothRastersMustShowOffsetStems() {
        var g = ink();
        var sharp = g.clone();
        stroke(sharp, 65, 16, 3, 68);
        stroke(sharp, 76, 16, 3, 68);
        assertFalse(NaturalCancellation.confirmed(g, sharp, W, H, 100, 50, 20));
        assertFalse(NaturalCancellation.confirmed(sharp, g, W, H, 100, 50, 20));
        assertFalse(NaturalCancellation.confirmed(g, g, W, H, 100, 50, 20));
        assertFalse(NaturalCancellation.confirmed(g, g.clone(), W, H, 100, 10, 20));
    }

    @Test public void repeatedSharpMayRecheckThePreviousRow() {
        var before = new ScoreNoteEvent(0, .2f, 4, 1, 2, .5f, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_SHARP, 0).withStemDirection(-1);
        var after = new ScoreNoteEvent(0, .625f, 4, 1, 2, .54f, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_SHARP, 0).withStemDirection(-1);
        var g = ink();
        assertTrue(NaturalCancellation.repeatedSharp(List.of(before, after), 1, g, g.clone(),
                W, H, W, 100, 20));
        assertFalse(NaturalCancellation.repeatedSharp(List.of(before.withStaffStep(5), after), 1, g, g.clone(),
                W, H, W, 100, 20));
        assertFalse(NaturalCancellation.repeatedSharp(List.of(before.withStemDirection(1), after), 1,
                g, g.clone(), W, H, W, 100, 20));
        var white = new byte[g.length];
        Arrays.fill(white, (byte) 255);
        assertFalse(NaturalCancellation.repeatedSharp(List.of(before, after), 1, g, white,
                W, H, W, 100, 20));
    }
}
