// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public final class LateDyadFleckTest {
    private static final int W = 230, H = 170;
    private final byte[] ink = new byte[W * H];

    private Object filled(Class<?> c, int x, int y) throws Exception {
        var ctor = c.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        int area = 0;
        for (int dy = -9; dy <= 9; dy++)
            for (int dx = -11; dx <= 11; dx++)
                if (dx * dx * 81 + dy * dy * 121 <= 121 * 81) {
                    ink[(y + dy) * W + x + dx] = 0;
                    area++;
                }
        return ctor.newInstance(area, x - 11, x + 11, y - 9, y + 9, (float) x, (float) y);
    }

    private int dots(boolean chord, boolean shaft, int returnX, int dotX) throws Exception {
        Arrays.fill(ink, (byte) 245);
        Class<?> c = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var heads = new ArrayList<>();
        var lower = filled(c, 60, 100);
        heads.add(lower);
        if (chord) heads.add(filled(c, 60, 50));
        heads.add(filled(c, 120, 70));
        heads.add(filled(c, returnX, 100));
        if (shaft)
            for (int y = 70; y <= 138; y++) ink[y * W + 109] = 0;
        for (int dy = -2; dy <= 2; dy++)
            for (int dx = -2; dx <= 2; dx++)
                if (dy * dy + dx * dx <= 5) ink[(90 + dy) * W + dotX + dx] = 0;
        var method = AugmentationDotCount.class.getDeclaredMethod("countAugmentationDots",
                List.class, c, float.class, byte[].class, int.class, int.class,
                boolean.class, List.class, List.class);
        method.setAccessible(true);
        return (int) method.invoke(null, List.of(), lower, 20f, ink, W, H, false, List.of(), heads);
    }

    @Test public void lateFleckBesideInterveningStemDoesNotDotRepeatedAccompaniment() throws Exception {
        assertEquals(0, dots(true, true, 180, 101));
    }

    @Test public void normalDotSlotSurvives() throws Exception {
        assertEquals(1, dots(true, true, 180, 85));
    }

    @Test public void requiresIndependentStem() throws Exception {
        assertEquals(1, dots(true, false, 180, 101));
    }

    @Test public void requiresSimultaneousUpperHead() throws Exception {
        assertEquals(1, dots(false, true, 180, 101));
    }

    @Test public void preservesUnevenRhythm() throws Exception {
        assertEquals(1, dots(true, true, 157, 101));
    }
}
