// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class PairedStaccatoAugmentationTest {
    private static final int WIDTH = 300;
    private static final int HEIGHT = 240;
    private static final float GAP = 16;

    @Test
    public void acceptsTheFollowingStaccatoInEitherStemDirection() throws Exception {
        assertTrue(witness(1, true));
        assertTrue(witness(-1, true));
    }

    @Test
    public void preservesPotentialDoubleDotsWithoutTheFirstStaccato() throws Exception {
        assertFalse(witness(1, false));
        assertFalse(witness(-1, false));
    }

    private static boolean witness(int direction, boolean earlierStaccato) throws Exception {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        int first = orientedY(96, direction);
        int next = orientedY(112, direction);
        oval(gray, 120, first, 10, 8);
        oval(gray, 162, next, 10, 8);
        oval(gray, 139, orientedY(91, direction), 4, 4);
        oval(gray, 161, orientedY(92, direction), 3, 3);
        if (earlierStaccato) oval(gray, 120, orientedY(77, direction), 3, 3);
        stem(gray, 120 - 9 * direction, first, orientedY(181, direction));
        stem(gray, 162 - 9 * direction, next, orientedY(183, direction));

        Class<?> component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        Constructor<?> box =
                component.getDeclaredConstructor(
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        int.class,
                        float.class,
                        float.class);
        box.setAccessible(true);
        Object a = body(box, 120, first, 10, 8, 280);
        Object b = body(box, 162, next, 10, 8, 280);
        Object firstDot = body(box, 139, orientedY(91, direction), 4, 4, 49);
        Object secondDot = body(box, 161, orientedY(92, direction), 3, 3, 29);
        Method method =
                DetachedDotEvidence.class.getDeclaredMethod(
                        "widelySpacedStaccatoPair",
                        byte[].class,
                        int.class,
                        int.class,
                        component,
                        component,
                        component,
                        List.class,
                        float.class);
        method.setAccessible(true);
        return (boolean)
                method.invoke(null, gray, WIDTH, HEIGHT, a, firstDot, secondDot, List.of(b), GAP);
    }

    private static Object body(Constructor<?> box, int x, int y, int rx, int ry, int area)
            throws ReflectiveOperationException {
        return box.newInstance(area, x - rx, x + rx, y - ry, y + ry, (float) x, (float) y);
    }

    private static int orientedY(int y, int direction) {
        return direction == 1 ? y : HEIGHT - y;
    }

    private static void stem(byte[] gray, int x, int start, int end) {
        for (int y = Math.min(start, end); y <= Math.max(start, end); y++) {
            gray[y * WIDTH + x] = 0;
            gray[y * WIDTH + x + 1] = 0;
        }
    }

    private static void oval(byte[] gray, int x, int y, int rx, int ry) {
        for (int dx = -rx; dx <= rx; dx++) {
            for (int dy = -ry; dy <= ry; dy++) {
                double sx = (double) dx / rx;
                double sy = (double) dy / ry;
                if (sx * sx + sy * sy <= 1) gray[(y + dy) * WIDTH + x + dx] = 0;
            }
        }
    }

    @Test
    public void projectedEndpointsNeedBothRailsAndBothMarks() throws Exception {
        byte[] raw = new byte[WIDTH * HEIGHT];
        Arrays.fill(raw, (byte) 255);
        oval(raw, 120, 144, 9, 8);
        oval(raw, 151, 126, 9, 8);
        oval(raw, 120, 162, 3, 3);
        oval(raw, 151, 144, 3, 3);
        stem(raw, 128, 144, 65);
        stem(raw, 159, 126, 65);
        for (int y : new int[]{65, 77})
            for (int row = y; row < y + 8; row++)
                Arrays.fill(raw, row * WIDTH + 128, row * WIDTH + 161, (byte) 20);
        Class<?> component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var box = component.getDeclaredConstructors()[0];
        box.setAccessible(true);
        Object head = body(box, 120, 144, 9, 8, 228);
        Object peer = body(box, 151, 126, 9, 8, 228);
        Object dot = body(box, 151, 144, 3, 3, 29);
        var test = AugmentationDotCount.class.getDeclaredMethod("pairedLowerMarks",
                byte[].class, byte[].class, int.class, int.class, component, component,
                List.class, float.class, boolean.class);
        test.setAccessible(true);
        byte[] page = raw.clone();
        for (int y = 103; y < 107; y++) Arrays.fill(page, y * WIDTH + 128, y * WIDTH + 130, (byte) 255);
        assertTrue((boolean) test.invoke(null, page, raw, WIDTH, HEIGHT, head, dot, List.of(peer), GAP, true));
        byte[] broken = page.clone();
        for (int y = 77; y < 85; y++) broken[y * WIDTH + 145] = (byte) 255;
        assertFalse((boolean) test.invoke(null, broken, raw, WIDTH, HEIGHT, head, dot, List.of(peer), GAP, true));
        for (int y = 158; y < 167; y++) Arrays.fill(raw, y * WIDTH + 116, y * WIDTH + 125, (byte) 255);
        assertFalse((boolean) test.invoke(null, page, raw, WIDTH, HEIGHT, head, dot, List.of(peer), GAP, true));
    }
}
