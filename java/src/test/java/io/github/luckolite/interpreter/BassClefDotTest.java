// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class BassClefDotTest {
    private static final int W = 180, H = 150, X = 81, Y = 28, G = 20;

    private static byte[] scene(boolean bulb, boolean tail, boolean lower) {
        byte[] pixels = new byte[W * H];
        Arrays.fill(pixels, (byte) 255);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            double u = (x - X) / (double) G, v = (y - Y) / (double) G;
            if (v >= 0 && v <= 4 && y % G == Y % G
                    || Math.hypot(u, v - .5) < .24 || lower && Math.hypot(u, v - 1.5) < .24
                    || bulb && Math.hypot(u + 2.22, v - 1) < .41
                    || v <= 1.1 && Math.abs(Math.hypot(u + 1.58, v - 1.06) - .96) < .105
                    || tail && v >= 1 && v < 3.3 && Math.abs(u + .62 + .36 * (v - 1) * (v - 1)) < .24)
                pixels[y * W + x] = 0;
        }
        return pixels;
    }

    private static Object dot(int y) throws Exception {
        return IncomingTieGridScenes.make("Component", 66, X - 4, X + 4, y - 4, y + 4, (float) X, (float) y);
    }

    private static int remaining(byte[] gray, byte[] raw, boolean pair, boolean reverse) throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("removeBassClefDots",
                List.class, List.class, List.class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        List<Object> heads = new ArrayList<>();
        heads.add(dot(Y + G / 2));
        if (pair) heads.add(reverse ? 0 : 1, dot(Y + 3 * G / 2));
        heads.add(dot(Y + 7 * G / 2));
        var staff = new OmrScoreInterpreter.Staff(Y, Y + G * 4, G);
        method.invoke(null, heads, List.of(staff), List.of(new MeasureRegion(.43f, .97f, 0f, 1f)),
                gray, raw, W, H);
        return heads.size();
    }

    @Test
    public void twoClefDotsAreRemovedTogetherAndLeaveTheLowerAttack() throws Exception {
        byte[] ink = scene(true, true, true);
        assertEquals(1, remaining(ink, ink.clone(), true, false));
        assertEquals(1, remaining(ink, ink.clone(), true, true));
    }

    @Test
    public void aChordSurvivesWithoutAnIndependentCurlAndBothDots() throws Exception {
        byte[] ink = scene(true, true, true);
        assertEquals(3, remaining(ink, ink, true, false));
        assertEquals(2, remaining(ink, ink.clone(), false, false));
        assertEquals(3, remaining(ink, scene(false, true, true), true, false));
        assertEquals(3, remaining(ink, scene(true, false, true), true, false));
        assertEquals(3, remaining(scene(true, true, false), ink, true, false));
    }
}
