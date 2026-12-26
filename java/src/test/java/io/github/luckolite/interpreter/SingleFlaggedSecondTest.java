// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class SingleFlaggedSecondTest {
    private static final int W = 320, H = 280, X = 155, Y = 140, G = 20;

    private static final class Pair {
        final byte[] labels = new byte[W * H], ink = new byte[W * H];
        byte[] raw;

        Pair(int side) {
            Arrays.fill(ink, (byte) 255);
            for (int n : new int[]{-1, 1})
                for (int x = -10; x <= 10; x++)
                    for (int y = -9; y <= 9; y++)
                        if (x * x / 110f + y * y / 85f <= 1)
                            print(X + n * 11 + x, Y - n * 5 + y, OmrMeasurePostProcessor.NOTEHEAD);
            stem(side);
            for (int dy = 1; dy <= 42; dy++) {
                int offset = Math.min(17, dy / 2 + 2);
                for (int dx = offset - 3; dx <= offset + 3; dx++)
                    print(X + dx, Y - side * (70 - dy), OmrMeasurePostProcessor.SYMBOL);
            }
            raw = ink.clone();
        }

        void print(int x, int y, byte label) {
            labels[y * W + x] = label;
            ink[y * W + x] = 0;
        }

        void stem(int side) {
            for (int d = 0; d <= 70; d++) print(X, Y - d * side, OmrMeasurePostProcessor.STEM_OR_REST);
        }

        int flag() throws Exception {
            var head = IncomingTieGridScenes.make("Component", 620, X - 21, X + 21, Y - 14, Y + 14,
                    (float) X, (float) Y);
            var left = IncomingTieGridScenes.make("Component", 310, X - 21, X - 1, Y - 4, Y + 14,
                    X - 11f, Y + 5f);
            var right = IncomingTieGridScenes.make("Component", 310, X + 1, X + 21, Y - 14, Y + 4,
                    X + 11f, Y - 5f);
            var method = OmrScoreInterpreter.class.getDeclaredMethod("sharedSecondFlag",
                    byte[].class, byte[].class, byte[].class, int.class, int.class,
                    head.getClass(), List.class, float.class);
            method.setAccessible(true);
            return (int) method.invoke(null, labels, ink, raw, W, H, head, List.of(left, right), (float) G);
        }
    }

    @Test
    public void flagFollowsTheOnlyCommonShaft() throws Exception {
        assertEquals(1, new Pair(1).flag());
        assertEquals(-1, new Pair(-1).flag());
    }

    @Test
    public void opposingStemOrMissingSourceInkPreventsTheChange() throws Exception {
        var opposed = new Pair(1);
        opposed.stem(-1);
        opposed.raw = opposed.ink.clone();
        assertEquals(0, opposed.flag());
        var missing = new Pair(1);
        for (int y = Y - 70; y < Y - 26; y++)
            Arrays.fill(missing.raw, y * W + X + 2, y * W + X + 26, (byte) 255);
        assertEquals(0, missing.flag());
    }
}
