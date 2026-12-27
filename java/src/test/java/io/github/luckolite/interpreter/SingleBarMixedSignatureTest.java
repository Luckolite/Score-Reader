// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original cancellation glyphs at a single bar, without source-score fixtures. */
public class SingleBarMixedSignatureTest {
    private void natural(JoinedSignatureSharpTest f, int x, int y) {
        for (int yy = y - 22; yy <= y + 9; yy++)
            for (int xx = x - 5; xx <= x - 4; xx++) f.ink(xx, yy, 3);
        for (int yy = y - 9; yy <= y + 22; yy++)
            for (int xx = x + 4; xx <= x + 5; xx++) f.ink(xx, yy, 3);
        for (int cy : new int[] {y - 8, y + 8})
            for (int yy = cy - 1; yy <= cy + 1; yy++)
                for (int xx = x - 4; xx <= x + 4; xx++) f.ink(xx, yy, 3);
    }

    private void flat(JoinedSignatureSharpTest f, int x, int y) {
        for (int yy = y - 28; yy <= y + 7; yy++)
            for (int xx = x; xx <= x + 2; xx++) f.ink(xx, yy, 3);
        for (int yy = y - 7; yy <= y + 7; yy++)
            for (int xx = x + 2; xx <= x + 12; xx++) {
                double r = Math.pow((xx - x - 3) / 9d, 2) + Math.pow((yy - y) / 7d, 2);
                if (r <= 1 && r >= .35) f.ink(xx, yy, 3);
            }
    }

    private JoinedSignatureSharpTest page(boolean bar) {
        var f = new JoinedSignatureSharpTest();
        f.row(100, 0, 0, false);
        for (int y = 70; y <= 180; y++)
            for (int x = 30; x <= 55; x++) {
                f.labels[y * JoinedSignatureSharpTest.W + x] = 0;
                f.gray[y * JoinedSignatureSharpTest.W + x] = (byte) 255;
            }
        if (bar) for (int x : new int[] {177, 178}) for (int y = 100; y <= 164; y++) f.ink(x, y, 1);
        return f;
    }

    @Test
    public void cancelledSharpsFollowedByOneFlatUseTheFlatKey() {
        var f = page(true);
        natural(f, 204, 100);
        natural(f, 225, 124);
        flat(f, 243, 132);
        assertEquals(List.of(-1), f.keys());
    }

    @Test
    public void cancelledFlatFollowedBySharpsUsesTheSharpKey() {
        var f = page(true);
        natural(f, 204, 132);
        f.sharp(225, 100);
        f.sharp(246, 124);
        assertEquals(List.of(2), f.keys());
    }

    @Test
    public void mixedLocalChordAccidentalsDoNotChangeKeyWithoutBar() {
        var f = page(false);
        natural(f, 204, 132);
        f.sharp(225, 100);
        f.sharp(246, 124);
        assertEquals(List.of(), f.keys());
    }

    @Test
    public void invalidNewSignatureOrderIsRejected() {
        var f = page(true);
        natural(f, 204, 132);
        f.sharp(225, 100);
        f.sharp(246, 108);
        assertEquals(List.of(), f.keys());
    }

    @Test
    public void cancellationDoesNotModifySourceMasks() {
        var f = page(true);
        natural(f, 204, 132);
        f.sharp(225, 100);
        f.sharp(246, 124);
        var labels = f.labels.clone();
        var gray = f.gray.clone();
        f.keys();
        assertArrayEquals(labels, f.labels);
        assertArrayEquals(gray, f.gray);
    }

    @Test
    public void widerCancellationGapStillStartsTheNewKey() {
        var f = page(true);
        natural(f, 204, 132);
        f.sharp(238, 100);
        assertEquals(List.of(1), f.keys());
    }

    @Test
    public void widelySeparatedLocalAccidentalsAreNotASignature() {
        var f = page(true);
        natural(f, 204, 132);
        f.sharp(310, 100);
        assertEquals(List.of(), f.keys());
    }

    @Test
    public void wrongCancellationPitchDoesNotStartNewKey() {
        var f = page(true);
        natural(f, 204, 116);
        f.sharp(238, 100);
        assertEquals(List.of(), f.keys());
    }

    @Test
    public void wrongNewSignaturePitchDoesNotStartNewKey() {
        var f = page(true);
        natural(f, 204, 132);
        f.sharp(238, 108);
        assertEquals(List.of(), f.keys());
    }

    @Test
    public void shortStemCannotSupplyBoundary() {
        var f = page(false);
        for (int y = 115; y <= 151; y++) f.ink(178, y, 1);
        natural(f, 204, 132);
        f.sharp(238, 100);
        assertEquals(List.of(), f.keys());
    }

    @Test
    public void nearbyPlayedNoteKeepsAccidentalsLocal() {
        var f = page(true);
        natural(f, 204, 132);
        f.sharp(238, 100);
        for (int y = 96; y <= 104; y++) for (int x = 246; x <= 258; x++) f.ink(x, y, 2);
        assertEquals(List.of(), f.keys());
    }

    @Test
    public void printedSingleBarWithoutSemanticStemStillWorks() {
        var f = page(true);
        for (int y = 100; y <= 164; y++)
            for (int x : new int[] {177, 178}) f.labels[y * f.W + x] = 0;
        natural(f, 204, 132);
        f.sharp(238, 100);
        assertEquals(List.of(1), f.keys());
    }


    private List<Integer> reversal(boolean intoFlats, boolean missing, int shift) {
        return reversal(intoFlats, missing, shift, 0, true);
    }

    private List<Integer> reversal(boolean intoFlats, boolean missing, int shift,
            int erasure, boolean sourceOnly) {
        return reversal(intoFlats, missing, shift, erasure, sourceOnly, 0);
    }

    private List<Integer> reversal(boolean intoFlats, boolean missing, int shift,
            int erasure, boolean sourceOnly, int trim) {
        var f = new JoinedSignatureSharpTest();
        int w = JoinedSignatureSharpTest.W, h = JoinedSignatureSharpTest.H;
        for (int top : new int[] {100, 300}) {
            f.row(top, intoFlats ? 1 : 0, 0, false);
            if (!intoFlats) flat(f, 80, top + 32);
            for (int y = top; y <= top + 64; y++)
                for (int x : new int[] {177, 178}) f.ink(x, y, 1);
            for (int y = top - 16; y <= top + 38; y++)
                for (int x = 340; x <= 360; x++) {
                    byte label = f.labels[y * w + x];
                    if (label == 1 || label == 2) f.ink(x - 220, y, label);
                }
            for (int dy : new int[] {32, 48})
                for (int y = -7; y <= 7; y++)
                    for (int x = -10; x <= 10; x++)
                        if (x * x * 49 + y * y * 100 <= 4900) f.ink(x + 295, top + dy + y, 2);
            for (int y = top - 16; y <= top + 48; y++) f.ink(305, y, 1);
            natural(f, 199, top + (intoFlats ? 0 : 32));
            if (top == 300 && trim > 0) {
                int middle = top + (intoFlats ? 0 : 32);
                for (int y = -22; y <= 22; y++)
                    if (Math.abs(y) > 22 - trim)
                        for (int x = 194; x <= 204; x++) f.labels[(middle + y) * w + x] = 0;
            }
            int position = 216 + (top == 100 ? 0 : shift);
            if (intoFlats) {
                if (top == 100 || !missing) flat(f, position, top + 32);
                flat(f, 252, top + 48);
                flat(f, 269, top + 32);
            } else {
                if (top == 100 || !missing) f.sharp(position, top);
                f.sharp(257, top + 48);
                f.sharp(274, top + 32);
            }
        }
        f.measures.clear();
        f.measures.add(new MeasureRegion(20f / w, 178f / w, 65f / h, 399f / h));
        f.measures.add(new MeasureRegion(178f / w, 620f / w, 65f / h, 399f / h));
        if (erasure == 0) return f.keys();
        var source = f.gray.clone();
        var plane = sourceOnly ? source : f.gray;
        int left = erasure == 1 ? 194 : 208;
        int right = erasure == 1 ? 204 : 228;
        for (int y = 272; y <= 360; y++)
            for (int x = left; x <= right; x++) plane[y * w + x] = (byte) 255;
        var keys = OmrScoreInterpreter.analyze(f.labels, f.gray, w, h, f.measures, source).keyChanges();
        return keys.stream().map(ScoreKeyChange::fifths).toList();
    }

    @Test public void clippedNaturalLabelRequiresOriginalStrokesAndOtherCopy() {
        for (boolean flats : new boolean[] {true, false}) {
            int prior = flats ? 1 : -1;
            assertEquals(List.of(prior, -prior), reversal(flats, false, 0, 0, false, 12));
            assertEquals(List.of(prior), reversal(flats, false, 0, 1, true, 12));
            assertEquals(List.of(prior), reversal(flats, false, 0, 1, false, 12));
            assertEquals(List.of(prior), reversal(flats, false, 0, 0, false, 14));
        }
    }

    @Test public void oneOpposingSignAndLocalAccidentalsRequireAlignedCopies() {
        for (boolean flats : new boolean[] {true, false}) {
            int prior = flats ? 1 : -1;
            assertEquals(List.of(prior, -prior), reversal(flats, false, 0));
            assertEquals(List.of(prior), reversal(flats, true, 0));
            assertEquals(List.of(prior), reversal(flats, false, 6));
            for (int erasure : new int[] {1, 2}) {
                assertEquals(List.of(prior), reversal(flats, false, 0, erasure, true));
                assertEquals(List.of(prior), reversal(flats, false, 0, erasure, false));
            }
        }
    }
}
