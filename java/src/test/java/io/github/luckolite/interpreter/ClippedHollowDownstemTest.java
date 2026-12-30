/*
 * Copyright 2026 Luckolite
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.Test;

public class ClippedHollowDownstemTest {
    private static final int WIDTH = 210, HEIGHT = 175, CENTER_X = 80, CENTER_Y = 80;
    private static final float GAP = 20;

    @Test public void enclosedSlantedOvalAndConnectedShaftProveTheClippedHalf() throws Exception {
        byte[] ink = scene(84, -.785, true, true);
        assertTrue(proved(ink, ink.clone()));
        assertFalse(proved(ink, ink));
    }

    @Test public void solidBodyWholeBodyAndDisjointPocketDoNotBorrowTheShaft() throws Exception {
        for (byte[] ink : new byte[][] {
                scene(84, -.785, false, true),
                scene(84, 0, true, true),
                scene(96, -.785, true, true)
        }) assertFalse(proved(ink, ink.clone()));
    }

    @Test public void detachedStemOrAperturePresentInOnlyOnePlaneCannotProveAHalf() throws Exception {
        byte[] positive = scene(84, -.785, true, true);
        byte[] noStem = scene(84, -.785, true, false);
        byte[] filled = scene(84, -.785, false, true);
        assertFalse(proved(noStem, noStem.clone()));
        assertFalse(proved(positive, noStem));
        assertFalse(proved(positive, filled));
        assertFalse(proved(filled, positive));
        byte[] separated = positive.clone();
        for (int y = 90; y <= 94; y++) separated[y * WIDTH + 74] = (byte) 255;
        assertFalse(proved(separated, separated.clone()));
    }

    private static byte[] scene(int bodyX, double angle, boolean hollow, boolean stem) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int y = CENTER_Y - 18; y <= CENTER_Y + 18; y++) {
            for (int x = bodyX - 18; x <= bodyX + 18; x++) {
                double dx = x - bodyX, dy = y - CENTER_Y;
                double u = dx * Math.cos(angle) + dy * Math.sin(angle);
                double v = -dx * Math.sin(angle) + dy * Math.cos(angle);
                boolean outer = u * u / 175 + v * v / 45 <= 1;
                boolean inner = u * u / 81 + v * v / 14 <= 1;
                if (outer && (!hollow || !inner)) ink[y * WIDTH + x] = 20;
            }
        }
        if (stem) for (int y = CENTER_Y; y <= CENTER_Y + 44; y++) ink[y * WIDTH + 74] = 20;
        return ink;
    }

    private static boolean proved(byte[] gray, byte[] raw) throws Exception {
        return proved(gray, raw, false);
    }

    private static boolean proved(byte[] gray, byte[] raw, boolean lower) throws Exception {
        Class<?> componentType = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        Constructor<?> constructor = componentType.getDeclaredConstructor(
                int.class, int.class, int.class, int.class, int.class, float.class, float.class);
        constructor.setAccessible(true);
        Object fragment = lower ? constructor.newInstance(151, 74, 93, 77, 90, 82f, 84f)
                : constructor.newInstance(60, 74, 83, 73, 87, (float) CENTER_X, (float) CENTER_Y);
        Method method = OmrScoreInterpreter.class.getDeclaredMethod("clippedHollowDownstem", byte[].class,
                byte[].class, int.class, int.class, componentType, float.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, gray, raw, WIDTH, HEIGHT, fragment, GAP);
    }

    @Test public void lowerLeftFragmentRequiresAnEnclosedSlopingPocketOnBothPlanes() throws Exception {
        byte[] ink = scene(88, -.785, true, true);
        byte[] opaque = scene(88, -.785, false, true);
        assertTrue(proved(ink, ink.clone(), true));
        assertFalse(proved(opaque, ink, true));
        assertFalse(proved(ink, opaque, true));
        byte[] flat = scene(88, 0, true, true);
        assertFalse(proved(flat, flat.clone(), true));
    }
}
