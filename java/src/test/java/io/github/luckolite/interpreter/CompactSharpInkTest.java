// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class CompactSharpInkTest {
    private static final int W = 90, X = W / 2;

    private byte[] glyph(int g, boolean clipped, boolean closed) {
        var ink = new byte[W * W];
        Arrays.fill(ink, (byte) 247);
        int half = Math.round(.22f * g);
        for (int i = -Math.round(1.4f * g); i <= 1.4f * g; i++) {
            int center = (X + i) * W + X;
            if (!clipped || i < .6f * g) ink[center - half] = (byte) 168;
            if (!clipped || i > -.6f * g) ink[center + half] = (byte) 168;
            for (int j = -half - 1; j <= half + 1; j++)
                if (Math.abs(Math.abs(i + .38 * j) - .5 * g) < .2 * g
                        || closed && Math.abs(i) < .5 * g)
                    ink[center + j] = 35;
        }
        return ink;
    }

    @Test public void bothSpinesAndThreeClearGapsMustSurviveBothRasters() {
        for (int gap : new int[]{6, 7, 8, 10}) {
            var clear = glyph(gap, false, false);
            var cut = glyph(gap, true, false);
            var solid = glyph(gap, false, true);
            assertTrue(PrintedLocalAccidentalInk.compactSharp(clear, clear.clone(), W, W, X, X, gap));
            assertFalse(PrintedLocalAccidentalInk.compactSharp(clear, cut, W, W, X, X, gap));
            assertFalse(PrintedLocalAccidentalInk.compactSharp(cut, clear, W, W, X, X, gap));
            assertFalse(PrintedLocalAccidentalInk.compactSharp(solid, solid, W, W, X, X, gap));
            assertFalse(PrintedLocalAccidentalInk.compactSharp(clear, clear, W, W, X, 1, gap));
            assertFalse(PrintedLocalAccidentalInk.compactSharp(clear, clear, W, W, 1, X, gap));
        }
    }
}
