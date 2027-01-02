// Copyright 2027 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import org.junit.Test;

public final class DividerStrokeSupportTest {
    private static final int WIDTH = 128, HEIGHT = 640, X = 64;
    private final byte[] labels = new byte[WIDTH * HEIGHT];
    private final byte[] source = new byte[labels.length];
    private final byte[] prepared = new byte[labels.length];

    @Test
    public void projectionIncludesEveryLeanAtBothExtremesOfThePitchFit() {
        float hint = 321.5f;
        for (float gap : new float[] {8, 9.25f, 12, 17.75f, 26, 31.5f})
            for (float shift : new float[] {-3, 0, 3})
                for (float scale : new float[] {.92f, 1f, 1.08f}) {
                    float fitted = gap * scale;
                    int top = Math.round(hint + shift * gap - 4 * fitted);
                    int bottom = Math.round(hint + shift * gap);
                    int lean = Math.max(2, Math.round(fitted * .7f));
                    for (int d = -lean; d <= lean; d++) {
                        Arrays.fill(labels, (byte) 0);
                        Arrays.fill(source, (byte) 255);
                        Arrays.fill(prepared, (byte) 255);
                        for (int y = top; y <= bottom; y++) {
                            int x = X - d / 2 + Math.round(d * (y - top) / (float) (bottom - top));
                            int at = y * WIDTH + x;
                            // Minimum independent row counts, using the two outer label columns.
                            if (y - top < fitted * 2.4f)
                                labels[at + (x < X ? -1 : 1)] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                            if (bottom - y < fitted * 2.6f) prepared[at] = source[at] = (byte) 154;
                        }
                        assertTrue(DividerStrokeSupport.possible(
                                labels, prepared, source, WIDTH, HEIGHT, X, hint, gap));
                    }
                }
    }

    @Test
    public void aStaffLineCannotSupplyMultipleRowsOfVerticalEvidence() {
        Arrays.fill(labels, OmrMeasurePostProcessor.STAFF);
        Arrays.fill(labels, 300 * WIDTH, 301 * WIDTH, OmrMeasurePostProcessor.SYMBOL);
        assertFalse(DividerStrokeSupport.possible(labels, prepared, source, WIDTH, HEIGHT, X, 320, 12));
        Arrays.fill(labels, OmrMeasurePostProcessor.STEM_OR_REST);
        Arrays.fill(prepared, (byte) 155);
        assertFalse(DividerStrokeSupport.possible(labels, prepared, source, WIDTH, HEIGHT, X, 320, 12));
        Arrays.fill(prepared, (byte) 154);
        assertTrue(DividerStrokeSupport.possible(labels, prepared, source, WIDTH, HEIGHT, X, 320, 12));
    }
}
