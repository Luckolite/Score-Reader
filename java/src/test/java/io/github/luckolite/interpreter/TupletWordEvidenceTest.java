// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public final class TupletWordEvidenceTest {
    private static final int W = 200, H = 72;
    private final byte[] ink = new byte[W * H];
    private final TripletRhythmDetector.Glyph digit = new TripletRhythmDetector.Glyph(92, 20, 105, 39);

    private void loop(int x, int y, int w, int h) {
        for (int dy = 0; dy < h; dy++)
            for (int dx = 0; dx < w; dx++)
                if (dx < 2 || dx >= w - 2 || dy < 2 || dy >= h - 2) ink[(y + dy) * W + x + dx] = 0;
    }

    private boolean word() {
        return TupletNumeralOwnership.inLetterRun(digit, ink, W, H);
    }

    @Test public void shortLettersAndAscenderCanExplainATupletShape() {
        Arrays.fill(ink, (byte) 255);
        loop(92, 20, 14, 20);
        assertFalse(word());
        loop(108, 27, 11, 13);
        loop(79, 27, 11, 13);
        assertFalse(word());
        loop(65, 20, 11, 20);
        assertTrue(word());
    }

    @Test public void elevatedTextAndEvenRowsOfNumeralsRemainIndependent() {
        Arrays.fill(ink, (byte) 255);
        loop(92, 20, 14, 20);
        for (int x : new int[]{62, 77, 108}) loop(x, 20, 11, 20);
        assertFalse(word());
        Arrays.fill(ink, (byte) 255);
        loop(92, 20, 14, 20);
        for (int x : new int[]{62, 77, 108}) loop(x, 17, 11, 13);
        assertFalse(word());
    }

    @Test public void touchingNeighboursStillOccupyTheLyricBaseline() {
        Arrays.fill(ink, (byte) 255);
        loop(92, 20, 14, 20);
        loop(108, 20, 17, 20);
        loop(127, 20, 17, 20);
        loop(146, 20, 15, 20);
        for (int y = 22; y < 38; y++) {
            Arrays.fill(ink, y * W + 112, y * W + 116, (byte) 0);
            Arrays.fill(ink, y * W + 135, y * W + 139, (byte) 0);
        }
        assertFalse(word());
        for (int y = 27; y < 30; y++) Arrays.fill(ink, y * W + 124, y * W + 128, (byte) 0);
        assertTrue(word());
        for (int y = 20; y < 40; y++) Arrays.fill(ink, y * W + 122, y * W + 130, (byte) 0);
        assertFalse(word());
    }

    @Test public void wordSpaceRequiresACompleteMixedHeightWord() {
        Arrays.fill(ink, (byte) 255);
        loop(92, 20, 14, 20);
        loop(59, 26, 11, 14);
        loop(46, 20, 11, 20);
        assertFalse(word());
        loop(33, 26, 11, 14);
        assertTrue(word());
        for (int offset : new int[]{0, -7}) {
            Arrays.fill(ink, (byte) 255);
            loop(92, 20, 14, 20);
            for (int x : new int[]{33, 46, 59}) loop(x + offset, 26, 11, 14);
            assertFalse(word());
            loop(46 + offset, 20, 11, 20);
            assertTrue(word() == (offset == 0));
        }
    }
}
