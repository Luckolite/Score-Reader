// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Original geometry for an accidental candidate whose ink belongs to a reduced grace flag. */
public class CompactGraceNaturalOwnershipTest {
    private static final int WIDTH = 192, HEIGHT = 180;
    private final byte[] labels = new byte[WIDTH * HEIGHT];
    private final byte[] gray = new byte[WIDTH * HEIGHT];
    private final Constructor<?> component;
    private final Method borrowedFlag;

    public CompactGraceNaturalOwnershipTest() throws ReflectiveOperationException {
        Arrays.fill(gray, (byte) 255);
        Class<?> owner = OmrScoreInterpreter.class;
        Class<?> shape = Class.forName(owner.getName() + "$Component");
        component = shape.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        component.setAccessible(true);
        borrowedFlag = owner.getDeclaredMethod("naturalOnPreviousFlag", byte[].class,
                byte[].class, int.class, int.class, shape, shape, List.class, float.class);
        borrowedFlag.setAccessible(true);
    }

    @Test
    public void twoPrintedHooksBelongToTheirCompactHead() throws ReflectiveOperationException {
        drawGraceFlag();
        assertTrue(ownsCandidate());
    }

    @Test
    public void detachedDoubleHookCannotBorrowTheNearbyHead() throws ReflectiveOperationException {
        drawGraceFlag();
        fill(86, 111, 2, 4, 255);
        assertFalse(ownsCandidate());
    }

    @Test
    public void aSeparateNaturalKeepsItsTwoSpinesAndCrossbars() throws ReflectiveOperationException {
        fill(86, 84, 2, 23, 0);
        fill(95, 91, 2, 24, 0);
        fill(87, 94, 9, 2, 0);
        fill(87, 104, 9, 2, 0);
        fill(74, 115, 13, 7, 0);
        assertFalse(ownsCandidate());
    }

    private void drawGraceFlag() {
        fill(86, 84, 2, 35, 0);
        fill(74, 115, 13, 7, 0);
        for (int root : new int[] {85, 94}) {
            for (int x = 0; x <= 10; x++) {
                int y = root + Math.round(x * 1.21f);
                fill(87 + x, y, 1, x < 8 ? 3 : 2, 0);
            }
        }
    }

    private boolean ownsCandidate() throws ReflectiveOperationException {
        var glyph = component.newInstance(118, 86, 98, 84, 114, 92f, 101f);
        var grace = component.newInstance(90, 73, 87, 113, 123, 80f, 118f);
        var note = component.newInstance(195, 111, 131, 102, 116, 122f, 109f);
        return (boolean) borrowedFlag.invoke(null, labels, gray, WIDTH, HEIGHT, glyph, note,
                List.of(grace, note), 16f);
    }

    private void fill(int left, int top, int width, int height, int value) {
        for (int y = top; y < top + height; y++)
            Arrays.fill(gray, y * WIDTH + left, y * WIDTH + left + width, (byte) value);
    }
}
