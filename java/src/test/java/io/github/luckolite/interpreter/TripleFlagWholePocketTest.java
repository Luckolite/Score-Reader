// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class TripleFlagWholePocketTest {
    private static final int WIDTH = 84;
    private static final int HEIGHT = 90;
    private static final float GAP = 10;

    @Test public void requiresThreeReturnsInBothPlanesAndTheSameShaft() throws Exception {
        byte[] triple = flag(3);
        byte[] doubleFlag = flag(2);
        Object pocket = component(47, 60, 32, 42, 53, 37);
        Object owner = component(35, 47, 57, 65, 41, 61);
        assertTrue(isFlagPocket(triple, triple.clone(), pocket, List.of(owner)));
        assertFalse(isFlagPocket(triple, doubleFlag, pocket, List.of(owner)));
        assertFalse(isFlagPocket(triple, triple.clone(), pocket, List.of()));
        Object separateHead = component(59, 73, 32, 42, 66, 37);
        assertFalse(isFlagPocket(triple, triple.clone(), separateHead, List.of(owner)));
    }


    @Test public void twoFlagReturnsCanEncloseAnApparentHalfHeadOverAChord() throws Exception {
        byte[] prepared = flag(2);
        for (int y = 57; y <= 64; y++) {
            for (int x = 36; x <= 58; x++) prepared[y * WIDTH + x] = 0;
        }
        byte[] original = prepared.clone();
        var chord = component(36, 59, 54, 65, 47, 61, 170);
        var pocket = component(46, 60, 32, 42, 53, 35);
        var guard = LedgerSpaceOwnership.class.getDeclaredMethod("doubleFlagChordPocket",
                byte[].class, byte[].class, int.class, int.class, componentType(), List.class, float.class);
        guard.setAccessible(true);
        assertTrue((boolean) guard.invoke(null, prepared, original, WIDTH, HEIGHT, pocket, List.of(chord), GAP));
        var half = component(58, 71, 32, 42, 64, 34);
        assertFalse((boolean) guard.invoke(null, prepared, original, WIDTH, HEIGHT, half, List.of(chord), GAP));
        assertFalse((boolean) guard.invoke(null, prepared, original, WIDTH, HEIGHT, pocket, List.of(), GAP));
        for (int x = 1; x <= 9; x++) {
            int y = 30 + x;
            for (int thickness = 0; thickness < 3; thickness++)
                original[(y + thickness) * WIDTH + 47 + x] = (byte) 255;
        }
        assertFalse((boolean) guard.invoke(null, prepared, original, WIDTH, HEIGHT, pocket, List.of(chord), GAP));
    }

    private static byte[] flag(int returns) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int y = 20; y <= 61; y++) ink[y * WIDTH + 47] = 0;
        for (int stripe = 0; stripe < returns; stripe++) {
            for (int dx = 1; dx <= 9; dx++) {
                int y = 22 + stripe * 8 + dx;
                for (int thick = 0; thick < 3; thick++) ink[(y + thick) * WIDTH + 47 + dx] = 0;
            }
        }
        for (int y = 57; y <= 65; y++) {
            for (int x = 35; x <= 47; x++) {
                if ((x - 41) * (x - 41) * 16 + (y - 61) * (y - 61) * 36 <= 576) {
                    ink[y * WIDTH + x] = 0;
                }
            }
        }
        return ink;
    }

    private static Class<?> componentType() throws Exception {
        return Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
    }

    private static Object component(int left, int right, int top, int bottom, float x, float y)
            throws Exception {
        return component(left, right, top, bottom, x, y, 48);
    }

    private static Object component(int left, int right, int top, int bottom, float x, float y, int area)
            throws Exception {
        var constructor = componentType().getDeclaredConstructor(
                int.class, int.class, int.class, int.class, int.class, float.class, float.class);
        constructor.setAccessible(true);
        return constructor.newInstance(area, left, right, top, bottom, x, y);
    }

    private static boolean isFlagPocket(byte[] prepared, byte[] original, Object pocket, List<?> heads)
            throws Exception {
        var method = LedgerSpaceOwnership.class.getDeclaredMethod("tripleFlagWholePocket",
                byte[].class, byte[].class, int.class, int.class, componentType(), List.class, float.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, prepared, original, WIDTH, HEIGHT, pocket, heads, GAP);
    }
}
