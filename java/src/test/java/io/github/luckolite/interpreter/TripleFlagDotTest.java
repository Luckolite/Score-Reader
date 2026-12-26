// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class TripleFlagDotTest {
    private static final int W = 120, H = 110;
    private static final NoteArticulationDetector.Anchor NOTE =
            new NoteArticulationDetector.Anchor(60, 35, 10, 0, null, 25, 65, 0, 2);

    private boolean attached(int flags, boolean broken) throws Exception {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int y = 35; y <= 80; y++) ink[y * W + 55] = 0;
        for (int i = 0; i < flags; i++)
            for (int dx = 1; dx <= 9; dx++)
                for (int dy = 2; dy <= 4; dy++)
                    ink[(80 - dx - dy - i * 8) * W + 55 + dx] = 0;
        int p = 45 * W + 62;
        int[] dots = {p, p + 1, p + W, p + W + 1};
        for (int pixel : dots) ink[pixel] = 0;
        for (int i = 2; i <= 13; i++) ink[p + i * W + 1] = (byte) 175;
        byte[] raw = ink.clone();
        if (broken) raw[p + 3 * W + 1] = (byte) 255;
        var dot = new NoteArticulationDetector.Glyph(62, 45, 63, 46, dots.length, dots);
        var method = NoteArticulationDetector.class.getDeclaredMethod("onContinuousStroke",
                dot.getClass(), NOTE.getClass(), byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, dot, NOTE, ink, raw, W, H);
    }

    @Test public void verifyReturnAndThreeSeparateRibbons() throws Exception {
        assertTrue(attached(3, false));
        assertFalse(attached(2, false));
        assertFalse(attached(3, true));
    }
}
