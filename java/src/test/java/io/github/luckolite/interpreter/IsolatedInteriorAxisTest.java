// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class IsolatedInteriorAxisTest {
    private static final int WIDTH = 200, HEIGHT = 160, X = 100, TOP = 61, GAP = 11, FLOOR = TOP + 4 * GAP;

    @Test public void detachedUpperInkDoesNotExtendTheRule() throws Exception {
        var source = notation(false);
        assertFalse((Boolean) method("finitePrefixRule", byte[].class, byte[].class,
                int.class, int.class, int.class, int.class, int.class, float.class)
                .invoke(null, source.clone(), source, WIDTH, HEIGHT, X, TOP, FLOOR, (float) GAP));
        assertTrue(isolated(new byte[WIDTH * HEIGHT], source, source.clone()));
    }

    @Test public void upperContinuityInEitherPlaneVetoesTheRecovery() throws Exception {
        var isolated = notation(false);
        var joined = notation(true);
        assertFalse(isolated(new byte[WIDTH * HEIGHT], isolated, joined));
        assertFalse(isolated(new byte[WIDTH * HEIGHT], joined, isolated));
    }

    @Test public void aNeighboringNoteheadVetoesTheRecovery() throws Exception {
        var labels = new byte[WIDTH * HEIGHT];
        for (int y = TOP - 4; y <= TOP - 1; y++) {
            for (int dx = 5; dx <= 8; dx++) labels[y * WIDTH + X + dx] = OmrMeasurePostProcessor.NOTEHEAD;
        }
        var source = notation(false);
        assertFalse(isolated(labels, source, source.clone()));
    }

    private static boolean isolated(byte[] labels, byte[] source, byte[] prepared) throws Exception {
        return (Boolean) method("isolatedInteriorAxis", byte[].class, byte[].class, byte[].class,
                int.class, int.class, int.class, int.class, int.class, float.class)
                .invoke(null, labels, prepared, source, WIDTH, HEIGHT, X, TOP, FLOOR, (float) GAP);
    }

    private static Method method(String name, Class<?>... args) throws Exception {
        var method = OmrMeasurePostProcessor.class.getDeclaredMethod(name,args);
        method.setAccessible(true);
        return method;
    }

    private static byte[] notation(boolean continuous) {
        var pixels = new byte[WIDTH * HEIGHT];
        Arrays.fill(pixels, (byte) 238);
        for (int line = 0; line < 5; line++) {
            int y = TOP + GAP * line;
            for (int x = 20; x < WIDTH - 20; x++) pixels[y * WIDTH + x] = 85;
        }
        mark(pixels, TOP - 11, continuous ? FLOOR : TOP - 4);
        mark(pixels, TOP, FLOOR);
        return pixels;
    }

    private static void mark(byte[] pixels, int start, int end) {
        for (int y = start; y <= end; y++) {
            pixels[y * WIDTH + X] = 30;
            pixels[y * WIDTH + X + 1] = 30;
        }
    }
}
