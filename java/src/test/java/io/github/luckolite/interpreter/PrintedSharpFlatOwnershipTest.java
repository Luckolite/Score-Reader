// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class PrintedSharpFlatOwnershipTest {
    private static final int W = 180, H = 180, X = 100, Y = 88, GAP = 16;
    private final byte[] gray = new byte[W * H];
    private final byte[] labels = new byte[W * H];

    public PrintedSharpFlatOwnershipTest() {
        Arrays.fill(gray, (byte) 255);
    }

    private void ink(int x, int y) {
        gray[y * W + x] = 0;
        labels[y * W + x] = OmrMeasurePostProcessor.CLEF_OR_KEY;
    }

    private void spine(int left, int end) {
        for (int x = left; x < left + 3; x++)
            for (int y = Y - 21; y <= Y + end; y++) ink(x, y);
    }

    private void sharp() {
        // The lower staff rule and beam meet the bottom of the sign.
        for (int x = 22; x <= 135; x++)
            for (int y = Y - 24; y <= Y + 24; y += GAP)
                gray[y * W + x] = 0;
        for (int y = Y + 22; y < Y + 30; y++)
            Arrays.fill(gray, y * W + 44, y * W + 100, (byte) 0);
        spine(70, 21);
        spine(78, 19);
        for (int x = 66; x <= 84; x++) {
            int slope = Math.round((76 - x) * .4f);
            for (int dy = -3; dy <= 3; dy++) {
                ink(x, Y - 8 + slope + dy);
                ink(x, Y + 8 + slope + dy);
            }
        }
    }

    private void flat() {
        for (int y = Y - 26; y <= Y + 14; y++)
            for (int x = 71; x <= 73; x++) ink(x, y);
        for (int y = Y - 7; y <= Y + 11; y++)
            for (int x = 72; x <= 85; x++) {
                double r = Math.pow((x - 74) / 11d, 2) + Math.pow((y - Y - 2) / 9d, 2);
                if (r >= .4 && r <= 1) ink(x, y);
            }
    }

    private boolean readsFlat() {
        return PrintedFlatGlyph.matchesOwnedInk(labels, gray, W, H, X, Y, GAP);
    }

    private static ScorePageInterpretation beamedPair() {
        var bar = new MeasureRegion(20f / W, 140f / W, 20f / H, 151.2f / H);
        var previous = new ScoreNoteEvent(0, 24f / 120, 6, 0, 1, 80f / H,
                false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1);
        var current = new ScoreNoteEvent(0, 80f / 120, 5, 0, 1, (float) Y / H,
                false, 0, 2, ScoreNoteEvent.ACCIDENTAL_SHARP, 0).withStemDirection(-1);
        var a = new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, 0)));
        var b = new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, 1)));
        var group = new ScoreBeamSource.Group("pair", List.of(a, b), List.of(3), List.of());
        return new ScorePageInterpretation(List.of(bar), List.of(previous, current))
                .withBeamSource(ScoreBeamSource.capture(0, 2, List.of(group), List.of()));
    }

    @Test
    public void aSecondSpineInsideTheBowlWindowRulesOutAFlat() {
        sharp();
        assertFalse(readsFlat());
    }

    @Test
    public void aTallRoundedBowlStopsShortOfASecondSpine() {
        flat();
        for (int y = Y - 14; y <= Y + 9; y++)
            for (int x = 80; x <= 82; x++) ink(x, y);
        for (int y = Y - 15; y <= Y - 12; y++)
            for (int x = 73; x <= 80; x++) ink(x, y);
        assertTrue(readsFlat());
    }

    @Test
    public void unrelatedInkCannotSupplyASecondFlatSpine() {
        flat();
        for (int y = Y - 21; y <= Y + 18; y++)
            gray[y * W + 79] = 0;
        assertTrue(readsFlat());
    }

    @Test
    public void staffCutsThroughBothSharpSpinesKeepTheSign() {
        sharp();
        for (int y : new int[] {Y - 8, Y + 8})
            Arrays.fill(labels, y * W + 60, y * W + 92, OmrMeasurePostProcessor.STAFF);
        assertFalse(readsFlat());
    }

    @Test
    public void twoSharpSpinesKeepTheWrittenPitchAcrossDoubleBeams() {
        sharp();
        var score = beamedPair();
        assertSame(score, PrintedAccidentalSpineRecovery.reconcileBeamedFlats(
                score, labels, gray, gray.clone(), W, H, mark -> fail("sharp replaced")));
    }

    @Test
    public void aSingleSpineAndBowlCanStillCorrectTheBeamedPitch() {
        flat();
        assertTrue(readsFlat());
        var score = beamedPair();
        var marks = new java.util.ArrayList<SourceLocalAccidental.ProvedMark>();
        var result = PrintedAccidentalSpineRecovery.reconcileBeamedFlats(
                score, labels, gray, gray.clone(), W, H, marks::add);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FLAT, result.notes().get(1).writtenAccidental());
        assertEquals(1, marks.size());
    }
}
